# bank-api

REST API do obsługi kont bankowych i przelewów, napisane w Javie 21 i Spring Boot 4.
Każde saldo wynika z **księgi podwójnego zapisu**. Przelewy są **idempotentne** i **bezpieczne
przy równoczesnych żądaniach**, a użytkownicy uwierzytelniają się tokenem **JWT**.

![CI](https://github.com/OskwarS/bank-api/actions/workflows/ci.yml/badge.svg)

## Technologie

Java 21 · Spring Boot 4.2 (Web MVC, Data JPA, Security / OAuth2 resource server) · PostgreSQL 17 ·
Flyway · JUnit 5 · Testcontainers · Docker · GitHub Actions

## Uruchomienie

Potrzebny jest Docker.

```bash
docker compose --profile full up --build
```

Ta komenda uruchamia PostgreSQL i API pod adresem <http://localhost:8080>. Czy aplikacja działa,
sprawdzisz poleceniem `curl localhost:8080/actuator/health`: powinno zwrócić
`{"status":"UP",...}`.

Do pracy w IDE uruchom samą bazę poleceniem `docker compose up -d`. Potem uruchom
`BankApiApplication` albo `TestBankApiApplication`; ta druga korzysta z tymczasowej bazy z
Testcontainers.

Testy (Docker musi być uruchomiony):

```bash
./mvnw verify
```

### Konfiguracja

| Zmienna środowiskowa | Domyślnie | Znaczenie |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5433/bankapi` | adres JDBC bazy |
| `DB_USERNAME` / `DB_PASSWORD` | `bankapi` / `bankapi` | dane logowania do bazy |
| `JWT_SECRET` | wartość deweloperska | klucz podpisu HS256, co najmniej 32 bajty |
| `JWT_TTL_MINUTES` | `60` | czas ważności tokenu w minutach |

## Architektura

Kod jest podzielony na pakiety według funkcji: `auth`, `account`, `ledger` i `common`. Każdy
pakiet ma własne warstwy kontrolera, serwisu i repozytorium. Encje nigdy nie wychodzą poza
warstwę serwisów. API przyjmuje i zwraca obiekty DTO, a każdy błąd wraca jako JSON w formacie
`ProblemDetail` (RFC 9457).

### Księga (ledger)

Baza nigdy nie przechowuje salda. Saldo to **suma wpisów danego konta w księdze**. Każda
operacja to jedna transakcja (`ledger_transaction`) z wpisami, które **sumują się do zera**.
Pieniądze mogą więc tylko się przemieszczać: nigdy nie powstają ani nie znikają. Wpłata pobiera
pieniądze z systemowego konta `EXTERNAL` w tej samej walucie.

```mermaid
erDiagram
    users ||--o{ accounts : "posiada"
    accounts ||--o{ ledger_entries : "ma"
    ledger_transactions ||--|{ ledger_entries : "składa się z (suma = 0)"
    users ||--o{ idempotency_keys : "używa"
    ledger_transactions ||--o| idempotency_keys : "wynik"

    accounts {
        uuid id PK
        uuid user_id FK
        char currency
        varchar kind
    }
    ledger_transactions {
        uuid id PK
        varchar type
        timestamptz created_at
    }
    ledger_entries {
        bigint id PK
        uuid transaction_id FK
        uuid account_id FK
        bigint amount_minor
    }
    idempotency_keys {
        uuid user_id PK
        varchar idempotency_key PK
        varchar request_hash
        uuid transaction_id FK
    }
```

Przykład: wpłata 100,00 zł, a potem przelew 25,00 zł do Boba.

| transakcja | konto | amount_minor |
|---|---|---|
| DEPOSIT | Alicja PLN | +10000 |
| DEPOSIT | EXTERNAL PLN | −10000 |
| TRANSFER | Alicja PLN | −2500 |
| TRANSFER | Bob PLN | +2500 |

Po tych operacjach Alicja ma 7500, Bob ma 2500, a konto EXTERNAL ma −10000. Wszystkie wpisy
sumują się do 0.

### Przelew krok po kroku

```mermaid
sequenceDiagram
    participant C as Klient
    participant S as Spring Security
    participant L as LedgerController
    participant I as IdempotencyService
    participant T as TransferService
    participant DB as PostgreSQL

    C->>S: POST /api/transfers + Bearer JWT + Idempotency-Key
    S->>S: sprawdza podpis, wystawcę i ważność (inaczej 401)
    S->>L: id zalogowanego użytkownika
    L->>L: walidacja treści żądania (inaczej 400)
    L->>I: execute(użytkownik, klucz, hash(treść))
    Note over I,DB: od tego miejsca jedna transakcja bazodanowa
    I->>DB: INSERT klucza ... ON CONFLICT DO NOTHING
    alt klucz był już użyty
        DB-->>I: 0 wierszy (czeka, jeśli inne żądanie trzyma klucz)
        I-->>L: ten sam transactionId albo 422, jeśli treść jest inna
    else nowy klucz
        I->>T: transfer(użytkownik, z, do, kwota)
        T->>DB: SELECT obu kont FOR UPDATE ORDER BY id
        T->>T: właściciel? (404) ta sama waluta? (422) dość środków? (422)
        T->>DB: INSERT transakcji + 2 wpisów (−kwota, +kwota)
        I->>DB: zapis transactionId przy kluczu
    end
    L-->>C: 201 {transactionId, fromAccountId, toAccountId, amountMinor}
```

## Endpointy

Wszystkie endpointy poza rejestracją, logowaniem i `/actuator/health` wymagają nagłówka
`Authorization: Bearer <token>`.

| Metoda | Ścieżka | Wynik |
|---|---|---|
| `POST` | `/api/auth/register` | 201 `{id, email}` albo 409, jeśli e-mail jest zajęty |
| `POST` | `/api/auth/login` | 200 `{accessToken}` albo 401 |
| `POST` | `/api/accounts` | 201: zakłada konto w `PLN`, `EUR` albo `USD` |
| `GET` | `/api/accounts` | konta zalogowanego użytkownika z saldami |
| `GET` | `/api/accounts/{id}` | jedno konto albo 404, jeśli nie należy do użytkownika |
| `POST` | `/api/accounts/{id}/deposits` | 201: wpłata pieniędzy spoza banku |
| `POST` | `/api/transfers` | 201: przelew; opcjonalny nagłówek `Idempotency-Key` (UUID) |
| `GET` | `/api/accounts/{id}/entries?page=0&size=20` | historia od najnowszych, `size` ≤ 100 |
| `GET` | `/actuator/health` | publiczny stan aplikacji |

Kwoty to liczby całkowite w **groszach** (najmniejszych jednostkach waluty): `12345` oznacza
123,45 zł.

```bash
B=http://localhost:8080
curl -X POST $B/api/auth/register -H 'Content-Type: application/json' \
     -d '{"email":"alicja@example.com","password":"password123"}'
TOKEN=$(curl -s -X POST $B/api/auth/login -H 'Content-Type: application/json' \
     -d '{"email":"alicja@example.com","password":"password123"}' | jq -r .accessToken)
AUTH="Authorization: Bearer $TOKEN"

FROM=$(curl -s -X POST $B/api/accounts -H "$AUTH" -H 'Content-Type: application/json' \
     -d '{"currency":"PLN"}' | jq -r .id)
TO=$(curl -s -X POST $B/api/accounts -H "$AUTH" -H 'Content-Type: application/json' \
     -d '{"currency":"PLN"}' | jq -r .id)

curl -X POST $B/api/accounts/$FROM/deposits -H "$AUTH" -H 'Content-Type: application/json' \
     -d '{"amountMinor":10000}'
curl -X POST $B/api/transfers -H "$AUTH" -H 'Content-Type: application/json' \
     -H "Idempotency-Key: $(uuidgen)" \
     -d "{\"fromAccountId\":\"$FROM\",\"toAccountId\":\"$TO\",\"amountMinor\":2500}"
curl "$B/api/accounts/$FROM/entries?page=0&size=20" -H "$AUTH"
```

### Kody odpowiedzi

| Kod | Kiedy |
|---|---|
| 400 | żądanie jest źle zbudowane: brak lub błędne pole, kwota ≤ 0, ułamek, wartość poza zakresem, to samo konto po obu stronach przelewu, złe parametry stronicowania |
| 401 | brak tokenu, token podrobiony lub przeterminowany, albo błędne dane logowania |
| 404 | konto nie istnieje **albo należy do kogoś innego** (API nie zdradza, który to przypadek) |
| 409 | e-mail jest już zarejestrowany |
| 422 | żądanie jest poprawne, ale łamie regułę: brak środków, różne waluty albo `Idempotency-Key` użyty ponownie z inną treścią |

## Decyzje projektowe

- **Grosze w typie `long`.** API nigdy nie używa liczb zmiennoprzecinkowych do pieniędzy.
  Wartość JSON w rodzaju `10.5` jest odrzucana, a nie obcinana. Pojedyncza operacja ma limit
  10⁹ zł, żeby suma salda nigdy nie zbliżyła się do przepełnienia.
- **Księga podwójnego zapisu.** Saldo jest wyliczane, a nie przechowywane, więc nie może się
  rozjechać z historią. Pełny ślad każdej operacji jest gratis.
- **Idempotencja.** Klient wysyła nagłówek `Idempotency-Key: <uuid>`. Klucz i przelew są
  zapisywane w **jednej transakcji bazodanowej**:
  - ponowienie z tym samym kluczem i tą samą treścią zwraca pierwotny wynik;
  - ten sam klucz z inną treścią daje 422;
  - nieudany przelew nie zostawia klucza, więc klient może go ponowić;
  - dwa równoległe żądania z jednym kluczem wykonują się po kolei dzięki kluczowi głównemu
    tabeli (`INSERT ... ON CONFLICT DO NOTHING`).
- **Kolejność blokad.** Przelew blokuje oba wiersze kont przez `SELECT ... FOR UPDATE` w
  **rosnącej kolejności id**, zanim sprawdzi saldo. Dzięki temu:
  - równoczesne przelewy z jednego konta nie zejdą poniżej zera;
  - dwa przeciwne przelewy (A→B i B→A) nie zakleszczą się.
- **404 zamiast 403** dla cudzych kont, żeby nie dało się sprawdzać, które id kont istnieją.
- **Schemat bazy tylko przez Flyway.** Hibernate działa w trybie `ddl-auto=validate`.

## Testy

Testy integracyjne działają na prawdziwym PostgreSQL w Testcontainers, przez MockMvc albo
bezpośrednio na serwisach. Obejmują:

- uwierzytelnianie: błędny, podrobiony i przeterminowany token;
- własność kont;
- walidację kwot;
- sumowanie się księgi do zera;
- reguły przelewów;
- współbieżność:
  - 400 przeciwnych przelewów naraz;
  - równoległe wypłaty, które nie mogą zejść poniżej zera;
  - zachowanie łącznej ilości pieniędzy;
- idempotencję, w tym 10 równoległych żądań z jednym kluczem;
- stronicowanie.

Żeby pokazać, że testy współbieżności potrafią wykryć błąd, sprawdziłem je, celowo psując kod:
usuwając blokady albo blokując w złej kolejności.
