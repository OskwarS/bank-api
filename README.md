# bank-api

A REST API for bank accounts and money transfers, built with Java 21 and Spring Boot 4.
Every balance comes from a **double-entry ledger**. Transfers are **idempotent** and **safe under
concurrency**, and users authenticate with **JWT**.

![CI](https://github.com/OskwarS/bank-api/actions/workflows/ci.yml/badge.svg)

## Tech stack

Java 21 · Spring Boot 4.2 (Web MVC, Data JPA, Security / OAuth2 resource server) · PostgreSQL 17 ·
Flyway · JUnit 5 · Testcontainers · Docker · GitHub Actions

## Run it

You need Docker.

```bash
docker compose --profile full up --build
```

This starts PostgreSQL and the API on <http://localhost:8080>. To check that it is up:
`curl localhost:8080/actuator/health` returns `{"status":"UP",...}`.

To develop from the IDE, start only the database with `docker compose up -d`. Then run
`BankApiApplication`, or `TestBankApiApplication` to use a throwaway Testcontainers database.

To run the tests (Docker must be running):

```bash
./mvnw verify
```

### Configuration

| Env variable | Default | Meaning |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5433/bankapi` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `bankapi` / `bankapi` | database credentials |
| `JWT_SECRET` | dev-only value | HS256 signing key, at least 32 bytes |
| `JWT_TTL_MINUTES` | `60` | token lifetime |

## Architecture

The code has one package per feature (`auth`, `account`, `ledger`, `common`). Each package has
its own controller, service and repository layers. Entities never leave the service layer; the
API speaks DTOs, and every error comes back as RFC 9457 `ProblemDetail` JSON.

### The ledger

The database never stores a balance. A balance is the **sum of the account's ledger entries**.
Every operation is one `ledger_transaction` with entries that **sum to zero**, so money can only
move and is never created or lost. A deposit takes its money from a system-owned `EXTERNAL`
account in the same currency.

```mermaid
erDiagram
    users ||--o{ accounts : owns
    accounts ||--o{ ledger_entries : "has"
    ledger_transactions ||--|{ ledger_entries : "consists of (sum = 0)"
    users ||--o{ idempotency_keys : uses
    ledger_transactions ||--o| idempotency_keys : "result of"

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

The example below shows a deposit of 100.00 PLN followed by a transfer of 25.00 PLN to Bob:

| transaction | account | amount_minor |
|---|---|---|
| DEPOSIT | Alice PLN | +10000 |
| DEPOSIT | EXTERNAL PLN | −10000 |
| TRANSFER | Alice PLN | −2500 |
| TRANSFER | Bob PLN | +2500 |

After it, Alice has 7500, Bob has 2500 and EXTERNAL has −10000. All entries sum to 0.

### A transfer, step by step

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Spring Security
    participant L as LedgerController
    participant I as IdempotencyService
    participant T as TransferService
    participant DB as PostgreSQL

    C->>S: POST /api/transfers + Bearer JWT + Idempotency-Key
    S->>S: verify signature, issuer, expiry (else 401)
    S->>L: authenticated user id
    L->>L: validate body (else 400)
    L->>I: execute(user, key, hash(body))
    Note over I,DB: one database transaction from here
    I->>DB: INSERT key ... ON CONFLICT DO NOTHING
    alt key already used
        DB-->>I: 0 rows (waits if another request holds it)
        I-->>L: same transactionId, or 422 if the body differs
    else new key
        I->>T: transfer(user, from, to, amount)
        T->>DB: SELECT both accounts FOR UPDATE ORDER BY id
        T->>T: owner? (404) same currency? (422) enough money? (422)
        T->>DB: INSERT transaction + 2 entries (−amount, +amount)
        I->>DB: store transactionId on the key
    end
    L-->>C: 201 {transactionId, fromAccountId, toAccountId, amountMinor}
```

## Endpoints

All endpoints except register, login and health need `Authorization: Bearer <token>`.

| Method | Path | Result |
|---|---|---|
| `POST` | `/api/auth/register` | 201 `{id, email}`, or 409 if the email is taken |
| `POST` | `/api/auth/login` | 200 `{accessToken}`, or 401 |
| `POST` | `/api/accounts` | 201: creates an account in `PLN`, `EUR` or `USD` |
| `GET` | `/api/accounts` | the caller's accounts with balances |
| `GET` | `/api/accounts/{id}` | one account, or 404 if it is not the caller's |
| `POST` | `/api/accounts/{id}/deposits` | 201: adds money from outside the bank |
| `POST` | `/api/transfers` | 201: moves money; optional `Idempotency-Key` header (UUID) |
| `GET` | `/api/accounts/{id}/entries?page=0&size=20` | history, newest first, `size` ≤ 100 |
| `GET` | `/actuator/health` | public health check |

Amounts are integers in **minor units**: `12345` means 123.45 PLN.

```bash
B=http://localhost:8080
curl -X POST $B/api/auth/register -H 'Content-Type: application/json' \
     -d '{"email":"alice@example.com","password":"password123"}'
TOKEN=$(curl -s -X POST $B/api/auth/login -H 'Content-Type: application/json' \
     -d '{"email":"alice@example.com","password":"password123"}' | jq -r .accessToken)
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

### Status codes

| Code | When |
|---|---|
| 400 | the request is malformed: missing or invalid field, amount ≤ 0, fraction, out of range, same source and target, bad paging |
| 401 | the token is missing, tampered or expired, or the login is wrong |
| 404 | the account does not exist **or belongs to someone else** (the API does not reveal which) |
| 409 | the email is already registered |
| 422 | the request is valid but breaks a rule: insufficient funds, currency mismatch, or an `Idempotency-Key` reused with a different body |

## Design decisions

- **Minor units in a `long`.** The API never uses floating point for money. A JSON value like
  `10.5` is rejected instead of being truncated, and each operation is capped at 10⁹ PLN so that
  balance sums stay far from overflow.
- **Double-entry ledger.** Balances are derived, never stored, so they cannot drift from
  history. The audit trail comes for free.
- **Idempotency.** The client sends `Idempotency-Key: <uuid>`. The key and the transfer are
  written in **one database transaction**:
  - A retry with the same key and body returns the original result.
  - The same key with a different body gets 422.
  - A failed transfer leaves no key behind, so the client can retry it.
  - Two parallel requests with one key are serialised by the primary key
    (`INSERT ... ON CONFLICT DO NOTHING`).
- **Locking order.** A transfer locks both account rows with `SELECT ... FOR UPDATE` in
  **ascending id order** before it checks the balance.
  - Concurrent transfers from one account cannot overdraw it.
  - Two opposite transfers (A→B and B→A) cannot deadlock.
- **404 instead of 403** for other users' accounts, so that account ids cannot be probed.
- **Schema by Flyway only.** Hibernate runs with `ddl-auto=validate`.

## Tests

The integration tests run against a real PostgreSQL in Testcontainers, through MockMvc or the
services directly. They cover:

- authentication: bad, tampered or expired tokens;
- ownership;
- validation of amounts;
- the ledger summing to zero;
- transfer rules;
- concurrency:
  - 400 opposite transfers;
  - parallel withdrawals that must not overdraw;
  - conservation of money;
- idempotency, including 10 parallel requests with one key;
- paging.

To show that the concurrency tests can fail, they were checked by breaking the code on purpose:
removing the locks, or locking in the wrong order.

More detail on every decision is in [docs/INTERVIEW-NOTES.md](docs/INTERVIEW-NOTES.md).
