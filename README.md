# Digital Payment System

A simulated INR wallet that records both sides of a transfer and lets customers follow settlement from acceptance to refund.

![Java 21](https://img.shields.io/badge/Java-21-19465e) ![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5.16-377544) ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18.4-336791) ![React](https://img.shields.io/badge/React-TypeScript-24638b)

[Quick start](QUICK_START.md) | [Developer docs](docs/README.md) | [API](docs/API_DOCUMENTATION.md) | [Design](docs/HLD.md) | [Tests](TEST_REPORT.md) | [Benchmarks](PERFORMANCE_REPORT.md)

## Business problem

A retry after a lost response must not debit the sender twice. Concurrent payments must respect the available balance and daily limit.

WalletService creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.

- Deposit demo funds, save recipients and confirm a transfer. Track pending, completed and failed payments.
- Filter statements, export CSV, download a PDF receipt and request full or partial refunds.
- Review disputes, reconcile balances and inspect queue activity from the admin dashboard.

![Digital Payment System in WebKit](docs/screenshots/dashboard.png)

[Wallet](docs/screenshots/wallet.png) | [Send payment](docs/screenshots/send-payment.png) | [Transaction history](docs/screenshots/transaction-history.png) | [Payment receipt](docs/screenshots/payment-receipt.png) | [Admin dashboard](docs/screenshots/admin-dashboard.png) | [Mobile view](docs/screenshots/mobile-view.png) | [Tablet](docs/screenshots/tablet.png) | [Login](docs/screenshots/login.png)

## Architecture

The Windows launcher runs one Spring Boot application from `backend/local-backend`. The Maven reactor also builds separate service modules. Those modules and the optional deployment examples are outside the local request path.

| Layer | Implementation |
|---|---|
| UI | React, TypeScript, Vite, Axios, TanStack Query, Recharts |
| API | Java 21, Spring MVC, Spring Security, JWT, Bean Validation |
| Storage | PostgreSQL, Flyway, Spring JDBC, HikariCP |
| Background work | Transactional outbox, scheduled workers, retries and reconciliation |
| Quality | Maven Wrapper, JUnit, Mockito, MockMvc, JaCoCo, Vitest, TypeScript checks (tsc --noEmit) |

~~~mermaid
 flowchart LR
  Browser[React and Vite] -->|Bearer JWT| MVC[Spring MVC]
  MVC -->|JDBC| DB[(PostgreSQL 18)]
  MVC --> Cache[Caffeine profile cache]
  DB -->|Outbox claim| Worker[LocalEvents]
  Worker -->|Transactional effects| DB
 ~~~

An authenticated request passes through Spring Security and the main business path follows **WalletController -> WalletService -> PaymentRepository**. Caffeine caches profiles. Transactional data stays in PostgreSQL.

<details>
<summary>Core entities and transaction sequence</summary>

~~~mermaid
erDiagram
 accounts ||--o| wallets : owns
 wallets ||--o{ transfers : sends
 payments ||--o{ refunds : reverses
 wallets ||--o{ deposits : receives
~~~

~~~mermaid
 sequenceDiagram
  participant UI
  participant API as WalletController
  participant DB as PostgreSQL
  participant W as LocalEvents
  UI->>API: Authenticated request with idempotency key
  API->>DB: Lock key and persist request with event
  DB-->>API: Commit
  API-->>UI: 202 and status URL
  W->>DB: Claim event and verify token
  W->>DB: Post ledger entries and settle or decline
  W->>DB: Mark success and commit
  UI->>API: Read status
  UI->>API: Full refund
  API->>DB: Lock original and write reversal
 ~~~

</details>

### PostgreSQL queue

~~~mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> PROCESSING: claim
    PROCESSING --> PROCESSING: reclaim expired lease
    PROCESSING --> RETRY: failure before sixth attempt
    RETRY --> PROCESSING: available_at reached
    PROCESSING --> DEAD_LETTER: sixth failure
    PROCESSING --> SUCCESS: transaction commits
~~~

Workers claim rows with `FOR UPDATE SKIP LOCKED`. A lease and claim token prevent a stale worker from completing reclaimed work. Backoff limits retries. Delivery may repeat, so handlers check business state before applying effects.

[HLD](docs/HLD.md) | [LLD and classes](docs/LLD.md) | [Database](docs/DATABASE_DESIGN.md) | [Queue recovery](docs/QUEUE_ARCHITECTURE.md) | [Concurrency](docs/CONCURRENCY.md) | [Patterns](docs/DESIGN_PATTERNS.md)

## Quick start

Use JDK 21, Maven 3.9.x, Node.js 24 with npm, Windows PowerShell 5.1 and PostgreSQL 18 at `localhost:5435`. From the repository root in CMD, run setup once and start the application.

~~~bat
setup-local.bat
start-local.bat
~~~

1. Enter existing database credentials only at the local prompt. Setup uses `digital_payment_db` with `payment_app` and `digital_payment_test_db` with `payment_test`.
2. Keep the generated `.env` private. See [.env.example](.env.example) for database variables and JWT configuration. With demo seeding enabled, use `customer1@payment.local` or `admin@payment.local` with the corresponding local demo password.
3. Open the [frontend](http://localhost:5181), [health check](http://localhost:8181/actuator/health) or [Swagger UI](http://localhost:8181/swagger-ui/index.html). Run `stop-local.bat` when finished.

Open `backend/pom.xml` in IntelliJ IDEA and `frontend/` in VS Code. The backend uses the local profile. The frontend uses Vite on port 5181. SQL utilities live in `database/`, verification tools in `scripts/` and design notes in `docs/`.

[Local setup](LOCAL_SETUP.md) | [pgAdmin](docs/PGADMIN_SETUP.md) | [IDE setup](docs/IDE_SETUP.md) | [Troubleshooting](docs/TROUBLESHOOTING.md)

## API example

Send `POST /api/v1/payments` to `http://localhost:8181` with a bearer token, JSON content type and a fresh `Idempotency-Key`. Reuse the key only when retrying the same request.

~~~json
{"sourceWallet":"<wallet UUID>","destinationWallet":"<recipient UUID>","amount":"10.00"}
~~~

HTTP 202 confirms persistence. Poll the returned payment URL until settlement reaches a terminal state. Use [OpenAPI](http://localhost:8181/v3/api-docs) for the local contract. The [Postman collection](postman/collection.json) targets the optional gateway.

## Verification

Run `test-local.bat` for local tests or `run-complete-verification.bat` for startup checks and regression tests. For module-level work, load the test environment first, then run these commands from the root.

~~~bat
cd backend
mvnw.cmd clean verify
cd ..\frontend
npm ci
npm run lint
npm run test
npm run build
~~~

| Local evidence | Result |
|---|---|
| Full Maven reactor | Passed, including optional service compilation |
| Tests | 39 Java and 12 frontend passed, 0 failed, 1 optional container test skipped |
| JaCoCo for local-backend | 95.28% lines and 81.82% branches |
| HTTP coverage | 34 of 38 OpenAPI operations returned success over HTTP. MockMvc exercised the remaining 4 |
| Local transaction benchmark | 141.82 completed operations/s over 500 operations with up to 100 callers |

The benchmark exercises application code and PostgreSQL in process. It includes follow-up work and cannot predict production HTTP capacity.

## Security and limitations

The local backend enforces authentication, roles and resource ownership. Optional service modules allow unauthenticated direct requests. Keep those ports private and do not deploy the sample stack on a public network. Refresh tokens rotate. Use synthetic data only. See [security notes](SECURITY.md).

A shared database simplifies atomic updates but limits throughput under lock contention. Profile caching is process-local. Before scaling out, measure connection wait time and test recovery across multiple JVMs. Future work includes automated cross-browser runs and longer contention tests.

## Author

**Rutvik Dhami** | Senior Software Engineer | [GitHub](https://github.com/rutvikpatel15) | [LinkedIn](https://www.linkedin.com/in/rutvik-dhami-140359220/)
