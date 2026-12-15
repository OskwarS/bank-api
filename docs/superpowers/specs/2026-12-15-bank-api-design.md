# bank-api: design

## Intent
A portfolio project for a Java backend recruitment (fintech context) by a
candidate with no prior Java experience and about one week. It must be solid,
explainable line by line, and use the stack recruiters expect: Spring Boot,
relational database, transactions, REST, tests, Docker.

## Goals
- REST API for accounts and money transfers.
- Correctness of money: ACID transactions, double-entry ledger, idempotent transfers.
- Authentication with JWT.
- Unit and integration tests (Testcontainers against real PostgreSQL).
- One-command run with Docker; clear README and architecture diagram.
- The author understands and can defend every part.

## Non-goals
- No frontend, no Kafka, no microservices in this week.
- No real payment-provider integration.

## Anti-goals
- Code the author cannot explain.
- Features claimed on the CV that are not in the repository.

## Constraints
- About one week; Java 21 (Corretto), Spring Boot 4.2.0, Maven wrapper.
- PostgreSQL 17 in Docker (host port 5433), schema managed only by Flyway.

## Approaches considered
- A. Single bank/payments service. Closest to interview topics; teaches Java and Spring from the basics.
- B. Several microservices with Kafka. Impressive, but too risky from zero Java in one week.
- C. A first, then extend with B. **Chosen**, scoped for now to stage 1 (A) as one solid project.
  Later stage (separate, independent transaction-analysis service) only after the main project is finished.

## Decided
- Package `pl.oskar.bankapi`, artifact `bank-api`.
- Layers: controller, service, repository; DTOs separate from entities.
- Hibernate `ddl-auto=validate`; no schema generation by the ORM.

## Left to the builder (my calls)
- Exact entity and endpoint shapes, error format, JWT library choice.
