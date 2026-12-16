# Notatki do rozmowy: decyzje w bank-api

Każda decyzja jest opisana w czterech punktach:
- **co** zostało zrobione;
- **dlaczego**;
- **jakie były alternatywy**;
- **jak to jest przetestowane**.

## 1. Pakiety według funkcji

**Co.** Kod jest podzielony na pakiety `auth`, `account`, `ledger` i `common`. W każdym z nich są
warstwy kontroler → serwis → repozytorium.

**Dlaczego.** Wszystko, co dotyczy jednej funkcji, leży w jednym miejscu. Łatwo to znaleźć i
łatwo by to było kiedyś wydzielić do osobnego modułu.

**Alternatywy.** Pakiety według warstw (`controllers`, `services`, `repositories`) są prostsze
na start, ale przy rozroście miesza się w nich wszystko ze wszystkim.

**Koszt.** `account` i `ledger` zależą od siebie nawzajem:
- `account` czyta saldo z `ledger`;
- `ledger` sprawdza właściciela konta przez `account`.

To świadomy kompromis.

**Test.** Encje nigdy nie wychodzą poza warstwę serwisów, a kontrolery zwracają tylko DTO
(rekordy w pakietach `dto`).

## 2. Pieniądze jako `long` w groszach

**Co.** Każda kwota to liczba całkowita w najmniejszej jednostce, czyli `amount_minor`
(12345 = 123,45 zł), plus kod waluty. Ułamek w JSON, np. `10.5`, jest odrzucany z kodem 400
(`accept-float-as-int=false`). Pojedyncza operacja ma limit 10¹¹ groszy.

**Dlaczego.**
- `double` nie przechowuje dokładnie 0,1, więc sumy by się rozjeżdżały.
- Jackson domyślnie po cichu obcinał `10.5` do `10`, czyli przyjmował inną kwotę niż wysłana.
- Limit chroni przed przepełnieniem `long` przy sumowaniu salda.

**Alternatywy.** `BigDecimal` jest dokładny, ale cięższy, a przy nim trzeba pilnować skali i
zaokrągleń. Typ `Money` z biblioteki JSR 354 to zależność ponad potrzebę.

**Test.** `DepositIntegrationTest.malformedAmountReturns400` i
`TransferIntegrationTest.malformedRequestReturns400` sprawdzają ułamek, wartość poza zakresem
`long`, kwotę ponad limit i `null`. W każdym przypadku saldo się nie zmienia.

## 3. Księgowość podwójnego zapisu i saldo liczone, nie przechowywane

**Co.** Każda operacja to jedna `ledger_transaction` z wpisami (`ledger_entries`), które
sumują się do zera. Saldo konta to `SUM(amount_minor)` jego wpisów. Wpisów nigdy się nie
zmienia; są tylko dopisywane.

**Dlaczego.**
- Saldo nie może się rozjechać z historią, bo jest z niej liczone.
- Każdą złotówkę da się prześledzić.
- Tak działa prawdziwa księgowość.

**Alternatywy.** Kolumna `balance` w tabeli kont jest szybsza w odczycie, ale wymaga
pilnowania, żeby zawsze zgadzała się z historią. Przy dużej skali stosuje się oba podejścia
naraz: rejestr jako źródło prawdy i zapamiętane saldo jako przyspieszenie.

**Test.**
- `depositEntriesSumToZero` i `transferMovesMoneyAndKeepsLedgerBalanced` sprawdzają wpisy
  pojedynczej transakcji.
- `totalMoneyIsConserved` sprawdza, że suma całego rejestru po 200 równoległych przelewach
  wynosi 0.

## 4. Konta EXTERNAL dla wpłat

**Co.** Migracja V4 tworzy po jednym systemowym koncie EXTERNAL na każdą walutę. Wpłata to
+kwota na koncie klienta i −kwota na koncie EXTERNAL.

**Dlaczego.** Bez tego wpłata miałaby jeden wpis i rejestr przestałby sumować się do zera.
Konto EXTERNAL reprezentuje „świat poza bankiem”.

**Alternatywy.** Można by traktować wpłaty jako wyjątek od zasady sumy zerowej, ale wtedy
zasada przestaje być niezmiennikiem.

**Test.** `externalAccountIsNotReachableByUsers` sprawdza, że użytkownik nie może zobaczyć
konta EXTERNAL ani na nie wpłacić (404). `unknownTargetReturns404` sprawdza, że nie można na
nie przelać.

## 5. Blokady pesymistyczne w stałej kolejności

**Co.** Przelew wykonuje kolejno:
1. `SELECT … FOR UPDATE` na obu kontach, **posortowanych po id**;
2. sprawdzenie salda;
3. zapis wpisów.

Wszystko dzieje się w jednej transakcji.

**Dlaczego.**
- Bez blokady 10 równoczesnych przelewów widzi to samo saldo i wszystkie przechodzą.
- Stała kolejność blokowania zapobiega zakleszczeniu. Bez niej A→B blokuje A i czeka na B,
  a jednocześnie B→A blokuje B i czeka na A.

**Alternatywy.**
- *Optymistyczne blokowanie* (`@Version`) przy dużej rywalizacji o to samo konto daje dużo
  ponowień.
- Izolacja `SERIALIZABLE` też działa, ale zrzuca ponawianie na aplikację.
- Atomowy `UPDATE accounts SET balance = balance - x WHERE balance >= x` wymaga kolumny salda.

**Test.** `TransferConcurrencyTest` uruchamia 16 wątków. Testy zostały sprawdzone przez
celowe psucie kodu:
- **złą kolejność blokowania** łapią `oppositeTransfersDoNotDeadlock` i
  `totalMoneyIsConserved`; PostgreSQL zgłasza wtedy „deadlock detected”;
- **całkowite usunięcie blokad** łapie `parallelTransfersNeverOverdrawWhenOnlyAFewFit`: bez
  blokad konto schodzi do −200.

Ciekawostka: test z planu (saldo 100, przelewy po 10) przechodził nawet bez blokad. Pula 10
połączeń przepuszcza 10 przelewów naraz, a one wydają dokładnie 100. Wniosek: test
współbieżności trzeba sprawdzić, psując kod.

## 6. Idempotencja (`Idempotency-Key`)

**Co.** Klient może wysłać nagłówek z UUID. Tabela `idempotency_keys` przechowuje
(użytkownik, klucz), skrót SHA-256 treści żądania i id transakcji.
- Powtórka z tą samą treścią dostaje ten sam wynik.
- Powtórka z inną treścią dostaje 422.
- Klucz zapisuje się **w tej samej transakcji co przelew**.

**Dlaczego.** Sieć zawodzi, a klient, który nie dostał odpowiedzi, ponawia żądanie. Bez klucza
pieniądze poszłyby dwa razy.

Klucz jest zapisywany w transakcji przelewu, więc nieudany przelew (np. brak środków) nie
zużywa klucza i można go ponowić.

Dwa równoległe żądania z tym samym kluczem: pierwszym krokiem jest
`INSERT … ON CONFLICT DO NOTHING`. Drugie żądanie czeka w bazie na zatwierdzenie pierwszego i
dopiero wtedy odtwarza jego wynik.

**Alternatywy.**
- Łapanie wyjątku duplikatu: w PostgreSQL psuje on całą transakcję.
- Klucze w Redisie: to dodatkowa infrastruktura i brak atomowości z zapisem w bazie.
- Zapisywanie całej odpowiedzi HTTP: tu wystarczy id transakcji, bo resztę odpowiedzi da się
  odtworzyć z żądania.

**Test.** `IdempotencyIntegrationTest` sprawdza:
- ponowienie z tym samym kluczem;
- inną treść z tym samym kluczem;
- tych samych kluczy u dwóch użytkowników;
- 10 równoległych żądań z jednym kluczem;
- nieudany przelew;
- zły format klucza.

Bez `ON CONFLICT` test równoległy pada z błędem duplikatu.

## 7. JWT jako serwer zasobów OAuth2

**Co.** `POST /api/auth/login` zwraca token JWT podpisany HS256. Token zawiera `sub` (id
użytkownika), `iss`, `iat` i `exp`. Spring Security sprawdza podpis, wystawcę i datę ważności.
Aplikacja nie trzyma sesji. Hasła są hashowane BCryptem.

**Dlaczego.** To standard dla API: każde żądanie jest samodzielne i serwer nic nie pamięta
między żądaniami. Użyłem gotowych elementów Springa (Nimbus), a nie własnego parsowania
tokenów.

**Alternatywy.**
- Sesje z ciasteczkiem: wymagają stanu na serwerze.
- RS256 (para kluczy) albo zewnętrzny serwer tożsamości, np. Keycloak: lepsze przy wielu
  usługach, przesada dla jednej.

**Test.** `AuthIntegrationTest` sprawdza tokeny podrobiony, przeterminowany i brakujący (401)
oraz złe hasło i nieznany e-mail (401). Sprawdzenie daty ważności zostało potwierdzone
mutacją: po wyłączeniu walidatora test pada.

## 8. 404 zamiast 403 dla cudzych kont

**Co.** Cudze konto i nieistniejące konto dają tę samą odpowiedź 404.

**Dlaczego.** Przy 403 atakujący wiedziałby, że konto o danym id istnieje, i mógłby w ten sposób
zbierać listę prawdziwych kont.

**Alternatywy.** 403 jest bardziej „dosłowne”, ale ujawnia istnienie zasobu.

**Test.**
- `otherUsersAccountReturns404`;
- `depositToForeignAccountReturns404`;
- `transferFromForeignAccountReturns404`: sprawdzony mutacją, bo bez sprawdzania właściciela
  obcy użytkownik mógł przelać sobie pieniądze;
- `foreignAccountReturns404` dla historii.

## 9. Kody statusów i ProblemDetail

**Co.** Błędy są zwracane w formacie RFC 9457 (`ProblemDetail`). Zasada podziału:
- **400**: źle zbudowane żądanie, widać to bez zaglądania do bazy (np. to samo konto po obu
  stronach przelewu);
- **422**: żądanie poprawne, ale łamie regułę biznesową, co wychodzi dopiero po sprawdzeniu
  stanu (saldo, waluta);
- 401, 404 i 409 zgodnie z ich znaczeniem.

**Dlaczego.** Program klienta podejmuje decyzje na podstawie kodu. Jeden format błędu w całym
API upraszcza obsługę po stronie klienta.

**Alternatywy.** Wszystkie błędy jako 400 albo własny format JSON. Granica 400/422 bywa
umowna; liczy się konsekwencja.

**Test.** Każdy test błędu sprawdza kod, a wiele z nich także pole `$.status` w JSON.

## 10. Schemat tylko przez Flyway

**Co.** Migracje V1–V5. Hibernate działa w trybie `ddl-auto=validate`, czyli tylko sprawdza, czy
encje pasują do tabel. Dodatkowe zabezpieczenia są w samej bazie:
- `CHECK` (kwota ≠ 0, dozwolone waluty);
- klucze obce;
- unikalny indeks: jedno konto EXTERNAL na walutę.

**Dlaczego.** Historia zmian schematu jest w gicie i można ją odtworzyć na każdym środowisku.
Baza sama broni swoich reguł, nawet gdyby aplikacja miała błąd.

**Alternatywy.**
- `ddl-auto=update` jest wygodne lokalnie, ale niebezpieczne na produkcji.
- Liquibase to podobne narzędzie z innym formatem migracji.

**Test.** Każdy start testów uruchamia wszystkie migracje na czystej bazie, a Hibernate je
waliduje.

## 11. Testcontainers zamiast H2

**Co.** Testy integracyjne startują prawdziwego PostgreSQL 17 w kontenerze.

**Dlaczego.** Blokady `FOR UPDATE`, `ON CONFLICT`, zakleszczenia i indeksy częściowe działają
różnie albo wcale w H2. Testowanie na innej bazie niż produkcyjna dawałoby fałszywe poczucie
bezpieczeństwa.

**Alternatywy.** H2 jest szybsze i nie wymaga Dockera; mocki repozytoriów niczego nie mówią o
SQL.

**Test.** Wszystkie testy integracyjne (51 w sumie). CI na GitHub Actions uruchamia je przy
każdym pushu.

## 12. Stronicowanie historii (offset)

**Co.** Endpoint `GET /api/accounts/{id}/entries?page&size` zwraca wpisy od najnowszych.
- Rozmiar strony: maksymalnie 100.
- Kolejność: `created_at DESC, id DESC`.
- Zapytanie obsługuje indeks `(account_id, created_at DESC, id DESC)`.

**Dlaczego.** Drugi klucz sortowania (`id`) rozstrzyga remisy, gdy dwa wpisy mają ten sam czas.
Bez niego kolejność byłaby przypadkowa, a strony mogłyby się nakładać.

**Alternatywy.** Stronicowanie kursorem (keyset, „daj 20 starszych niż X”) jest szybsze dla
dalekich stron i odporne na nowe wpisy w trakcie przeglądania. Offset jest prostszy i wystarcza
przy tej skali.

**Test.** `HistoryIntegrationTest`:
- kolejność wpisów;
- kolejne strony;
- strona za końcem;
- `size` 0, 101 i −1, `page` −1 i `abc` (wszystkie 400);
- cudze konto (404).

## 13. Docker i CI

**Co.**
- **Dockerfile wieloetapowy:** budowanie na JDK 21, uruchamianie na samym JRE 21, jako
  użytkownik bez uprawnień roota.
- **docker-compose:** `docker compose --profile full up --build` uruchamia bazę i API.
- **Konfiguracja:** przez zmienne środowiskowe (`DB_URL`, `JWT_SECRET`, …).
- **GitHub Actions:** `./mvnw verify` i budowa obrazu przy każdym pushu.

**Dlaczego.**
- Uruchomienie całości to jedna komenda.
- Obraz jest mniejszy (bez kompilatora).
- Sekret nie musi być w gicie.

**Alternatywy.**
- Buildpacks (`spring-boot:build-image`) robią obraz bez Dockerfile, ale mniej widać, co się
  dzieje.
- Jenkins albo GitLab CI zamiast GitHub Actions.

**Test.**
- Ręczny scenariusz w Dockerze: rejestracja, logowanie, dwa konta, wpłata, przelew wysłany dwa
  razy z tym samym kluczem i historia. Wszystkie salda się zgadzały.
- CI uruchamia pełny zestaw testów.
