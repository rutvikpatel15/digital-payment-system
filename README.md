# Digital Payment System

**Trace a payment from a Java client to two ledger entries and a signed webhook.** This open-source payment simulation and reference implementation uses simulated INR balances so you can test retries, concurrent transfers and refunds without moving real money.

![Java 21](https://img.shields.io/badge/Java-21-31506e)
![Spring Boot 3.5.16](https://img.shields.io/badge/Spring_Boot-3.5.16-39752c)
![PostgreSQL 18](https://img.shields.io/badge/PostgreSQL-18-336791)
![React 19](https://img.shields.io/badge/React-19-087ea4)
![TypeScript 5.9](https://img.shields.io/badge/TypeScript-5.9-3178c6)
![Maven 3.9](https://img.shields.io/badge/Maven-3.9-96264a)
[![MIT license](https://img.shields.io/badge/License-MIT-555)](LICENSE)
[![Local JaCoCo line coverage snapshot 95.41 percent](https://img.shields.io/badge/local_JaCoCo_snapshot-95.41%25-387641)](#testing)

[Quick start](#quick-start) · [Architecture](#architecture) · [Features](#features) · [Java SDK](#java-sdk) · [API documentation](#api-documentation) · [Testing](#testing) · [Performance](#performance) · [Contributing](#contributing) · [Roadmap](#roadmap)

A checkout can time out after the server has accepted it. Should the client submit again? This project makes that question observable. Replay an order with its original key, look up the same payment ID, then reconcile the resulting wallet balances. Use the standalone SDK in your own Java application or study the transaction boundaries in the Spring backend.

[Flow web client](docs/FRONTEND.md) · [Accessibility checks](docs/ACCESSIBILITY.md) · [Bundle measurements](docs/FRONTEND_PERFORMANCE.md)

[![Synthetic customer wallet with balance, deposit and payment controls](docs/images/flow-overview.png)](docs/GALLERY.md)

[Release rehearsal](docs/RELEASE.md) · [SDK quick start](docs/SDK_QUICKSTART.md) · [Screen gallery](docs/GALLERY.md) · [Developer documentation](docs/README.md) · [CI workflow](.github/workflows/ci.yml) · [Security](SECURITY.md)

## Quick start

You can [run a disposable payment](QUICK_START.md), [integrate the Java SDK](docs/SDK_QUICKSTART.md) or [pick a first contribution](docs/CONTRIBUTOR_TASKS.md).

On Windows, install Git, JDK 21, Maven 3.9.x, PostgreSQL 18 including server tools, Node.js 24 and npm. Set `JAVA_HOME` to the JDK. Use Windows PowerShell 5.1. The disposable demo needs no personal `.env`, existing database, Docker, Kafka or Redis.

~~~powershell
git clone https://github.com/rutvikpatel15/digital-payment-system.git
cd digital-payment-system
.\check-prerequisites.bat
.\start-demo.bat
~~~

Open the **printed frontend URL** and sign in with the temporary customer shown in the console. The demo runs Flyway, starts the backend and frontend on available loopback ports and seeds a refunded payment. Send INR 10 to the printed recipient wallet and inspect its status before requesting a refund. Run `.\stop-demo.bat` in a second console to shut down and remove the temporary database.

For a persistent Windows workspace, follow [installation](docs/INSTALLATION.md) and [configuration](docs/CONFIGURATION.md). Use a dedicated PostgreSQL instance on port 5435. Setup creates and migrates databases. Leave an absent `.env` for setup to generate securely. Keep existing credentials private.

~~~powershell
.\install-dependencies.bat
.\setup-local.bat
.\start-local.bat
.\status-local.bat
# When finished
.\stop-local.bat
~~~

Persistent defaults only · [React](http://localhost:5181) · [Backend](http://localhost:8181) · [Swagger UI](http://localhost:8181/swagger-ui/index.html) · [OpenAPI](http://localhost:8181/v3/api-docs) · [Health](http://localhost:8181/actuator/health)

Use `developer-menu.bat` for individual tasks. See [quick start](QUICK_START.md), [demo guide](docs/DEMO_GUIDE.md), [troubleshooting](docs/TROUBLESHOOTING.md) and [unverified Linux and macOS instructions](docs/INSTALLATION.md).

## Features

| Area | Local application |
|---|---|
| Authentication | Registration, login, JWT access, rotating refresh tokens, session revocation, password changes, roles and ownership checks |
| Wallet | Simulated deposits, transfers, saved beneficiaries, statement filters, CSV export and reconciliation |
| Payments | Asynchronous checkout, idempotent submission, cancellation while pending, partial and remaining refunds, disputes and PDF receipts |
| Accounting | Double-entry transfers, ordered locks, balance and daily spend checks, transaction rollback and invariant tests |
| Events | PostgreSQL outbox, worker leases, retries, signed webhooks, exponential backoff and dead-letter recovery |
| Development | Standalone Java client, Spring consumer, Swagger, Postman, architecture tests and isolated benchmarks |

## Architecture

~~~mermaid
flowchart LR
  UI[React dashboard] --> API[Spring Boot local backend]
  SDK[Java SDK] --> API
  API --> DB[(PostgreSQL 18)]
  Jobs[LocalEvents] --> DB
  Jobs --> W[WalletService]
  API --> W
  W --> DB
  Hooks[WebhookWorker] --> DB
  Hooks -->|signed POST when enabled| Receiver[Receiver]
~~~

One JVM hosts the local API and workers. PostgreSQL keeps the queue durable alongside the financial records. Outbound webhook delivery is disabled in the disposable UI demo.

[Ten detailed diagrams](docs/PAYMENT_FLOWS.md) · [High-level design](docs/HIGH_LEVEL_DESIGN.md) · [Low-level design](docs/LOW_LEVEL_DESIGN.md) · [Database](docs/DATABASE_DESIGN.md) · [Decision records](docs/adr/README.md)

[Distributed guarantees](docs/DISTRIBUTED_SYSTEMS.md) · [Capacity model](docs/CAPACITY_ESTIMATION.md) · [Interview guide](docs/SYSTEM_DESIGN_INTERVIEW.md)

### Engineering decisions

- **Replay safely.** [PaymentProcessing](backend/local-backend/src/main/java/com/rutvik/payment/local/PaymentProcessing.java) associates the key with the movement. Keep a stable key across ambiguous retries. A different amount or destination is a different intent.
- **Balance each transfer.** [WalletService](backend/local-backend/src/main/java/com/rutvik/payment/local/WalletService.java) and [PaymentRepository](backend/local-backend/src/main/java/com/rutvik/payment/local/PaymentRepository.java) post opposite amounts and update balances atomically. An exception rolls the posting back. A refund creates a reverse transfer, preserving the original history.
- **Serialize competing writers.** Lock wallets in Java UUID order. The five-client benchmark exposed a deadlock when foreign-key checks held key-share locks. Switching balance writers to `FOR NO KEY UPDATE` preserves writer exclusion while allowing those checks. [Lock analysis](docs/DATABASE_OPTIMIZATION.md)
- **Separate acceptance from settlement.** Submission commits the pending row and `payment.request` together. [LocalEvents](backend/local-backend/src/main/java/com/rutvik/payment/local/LocalEvents.java) claims durable work with a token and expiring lease. A later worker can reclaim abandoned work.
- **Expect duplicate callbacks.** [WebhookWorker](backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookWorker.java) records attempts. [Retry policy](backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookRetryPolicy.java) uses exponential delay, jitter and retry hints. Verify the signature over the original bytes and deduplicate by event ID.
- **Trace individual requests.** [CorrelationFilter](backend/local-backend/src/main/java/com/rutvik/payment/local/CorrelationFilter.java) supplies a correlation ID for matching API responses to logs. Keep this separate from the business idempotency key.

### Technology and repository map

| Location | Responsibility and dependencies |
|---|---|
| [backend](backend) | Java 21, Spring Boot 3.5.16, Spring Security, JDBC, Flyway, PostgreSQL 18, Actuator and springdoc 2.8.16 |
| [frontend](frontend) | React 19.3.1, TypeScript 5.9.3, Vite 6.4.6 and Vitest 4.1.12 from the lockfile |
| [payment-sdk-java](payment-sdk-java) · [examples](examples) | Java HTTP client and Jackson, with an optional Spring consumer |
| [database](database) · [migrations](backend/local-backend/src/main/resources/db/migration) | Provisioning assets and authoritative local Flyway history |
| [scripts](scripts) · [performance-tests](performance-tests) | PowerShell automation, isolated verification and load tooling. See [benchmark runner](docs/PERFORMANCE.md) |
| [docs](docs/README.md) · [postman](postman) | Guides, designs, request collection and environment |
| [.github](.github) · [Jenkinsfile](Jenkinsfile) | CI definitions for Maven and frontend checks |
| [monitoring](monitoring) · [docker](docker) · [kubernetes](kubernetes) | Optional observability and deployment examples |

The separate [gateway](backend/api-gateway) and [service modules](backend/services) explore distributed deployment with Spring Cloud 2025.0.3 and optional Kafka and Redis infrastructure. Some direct service routes allow unauthenticated access. Keep these modules private. The local API is the reference for the examples below.

## Java SDK

Install the [standalone client](payment-sdk-java) in your local Maven cache. The snapshot has no public Maven Central release.

~~~powershell
mvn.cmd -f payment-sdk-java/pom.xml install -DskipTests
~~~

~~~xml
<dependency>
  <groupId>com.rutvik.payment</groupId>
  <artifactId>payment-sdk-java</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
~~~

Use the backend origin without `/api/v1`. Supply synthetic credentials, funded wallets and distinct stable keys for the order and refund. The second submit below deliberately tests replay. The balance is informational. Only the database transaction can authorize spending.

<details>
<summary>Java 21 example — login, balance, replay, status, partial refund and signature verification</summary>

~~~java
import com.rutvik.payment.sdk.*;
import static com.rutvik.payment.sdk.PaymentClient.*;
import java.math.BigDecimal;
import java.util.UUID;

final class Checkout {
    static UUID pay(String origin, Credentials credentials, UUID from, UUID to,
                    String orderKey, String refundKey) throws Exception {
        try (var auth = PaymentClient.builder().baseUrl(origin).build()) {
            var token = auth.login(credentials).accessToken();
            try (var client = PaymentClient.builder().baseUrl(origin).accessToken(token).build()) {
                BigDecimal balance = client.wallet(from).balance();
                var order = new Movement(from, to, BigDecimal.TEN);
                UUID id = client.createPayment(order, orderKey).id();
                if (!client.createPayment(order, orderKey).id().equals(id))
                    throw new IllegalStateException("Different ID on replay");
                if ("COMPLETED".equals(client.payment(id).status()))
                    client.refund(id, new BigDecimal("2.50"), refundKey);
                return id;
            }
        } catch (PaymentException.Api rejected) {
            throw new IllegalStateException("Check the API response before retrying", rejected);
        }
    }

    static UUID verifiedId(String secret, byte[] body, String timestamp, String signature) {
        return new WebhookVerifier(secret).verify(body, timestamp, signature).id();
    }
}
~~~

</details>

This short example checks status once. If still pending, keep the ID and poll with a deadline before refunding. The [runnable checkout](payment-sdk-java/src/test/java/com/rutvik/payment/sdk/CheckoutExample.java) demonstrates bounded polling, partial and remaining refunds and transport errors. On a timeout, reconcile with the original key before issuing another operation.

[SDK setup](docs/SDK_GUIDE.md) · [Spring Boot integration](docs/SPRING_BOOT_INTEGRATION.md) · [Webhook receiver security](docs/WEBHOOK_SECURITY.md)

## API documentation

Local routes are relative to `/api/v1`. Send the access JWT as `Authorization: Bearer …` on protected requests. Use `Idempotency-Key` on financial writes below and record `X-Correlation-ID` from responses.

| Method | Route | Access | Success |
|---|---|---|---|
| POST | `/auth/register`, `/auth/login` | Public | 200 · token pair |
| POST | `/auth/refresh` | Refresh token | 200 · rotated session |
| GET | `/wallets/{id}` | Owner | 200 · balance |
| POST | `/wallets/{id}/deposits?amount=100` | Owner | 200 · simulated deposit |
| POST | `/wallets/transfers` | Sender | 200 · direct transfer |
| POST | `/payments` | Sender | 202 · accepted for processing |
| GET | `/payments/{id}` | Authorized account | 200 · current state |
| POST | `/payments/{id}/refund?amount=2.50` | Authorized account | 200 · partial refund, omit amount for remainder |
| GET | `/payments/{id}/document` | Authorized account | 200 · PDF receipt |
| GET | `/transactions?walletId={id}&page=0` | Owner | 200 · statement page |
| GET | `/webhooks` | Owner | 200 · subscriptions |

Missing or invalid authentication can return 401. A customer requesting an admin resource gets 403. Check the [API guide](docs/API_GUIDE.md) for request bodies and validation.

[Swagger](http://localhost:8181/swagger-ui/index.html) · [OpenAPI](http://localhost:8181/v3/api-docs) · [Postman](postman/collection.json) · [Environment](postman/local.postman_environment.json) · [API examples](docs/API_EXAMPLES.md) · [Webhooks](docs/WEBHOOKS.md)

## Testing

Run **.\verify-before-ci.bat** locally, including on uncommitted changes. [Manual CI](docs/CI_CD.md) requires an explicit request after verification. No Actions workflow here subscribes to pushes or pull requests. See [quality gates](docs/QUALITY_GATES.md) and [operator instructions](docs/GITHUB_ACTIONS.md).

Run from the repository root on Windows. The isolated workflow provisions temporary PostgreSQL 18 data, applies migrations and shuts down its cluster.

~~~powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
npm.cmd --prefix frontend run test
npm.cmd --prefix frontend run build
~~~

**Phase 15B local verification · 188 tests passed** — 125 backend, 20 SDK and 43 React. Frontend line coverage reached 85.92% with Vitest 4. See [checkout recovery and refund history](docs/API_GUIDE.md) and [open dependency findings](docs/DEPENDENCIES.md). The frontend production build passed. The categories below overlap and illustrate the suite.

| Selected checks | Passing tests included above |
|---|---:|
| Unit · MoneyPolicyTest and PaymentPolicyTest | 7 |
| Integration · PostingIntegrationTest and WalletLocalIntegrationTest | 38 |
| Concurrency · distributed ConcurrentTransferIntegrationTest alone | 3 |
| Architecture · backend and SDK | 6 + 1 |
| Webhooks · WebhookIntegrationTest alone | 13 |
| SDK · live HTTP subset | 6 |
| React · three Vitest files | 43 |

| JaCoCo scope | Lines | Line coverage | Branches |
|---|---:|---:|---:|
| **Backend aggregate** | **1,165/1,221** | **95.41%** | **574/641 (89.55%)** |
| Local backend | 908/935 | 97.11% | 442/499 |
| ↳ Webhook package within local backend | 228/234 | 97.44% | included above |
| Gateway | 17/18 | 94.44% | 2/2 |
| Authentication | 53/59 | 89.83% | 22/22 |
| User | 13/18 | 72.22% | 2/2 |
| Wallet | 100/102 | 98.04% | 65/74 |
| Payment | 51/56 | 91.07% | 31/32 |
| Ledger | 14/19 | 73.68% | 4/4 |
| Notification | 9/14 | 64.29% | 6/6 |
| SDK, separate | 178/187 | 95.19% | 94/130 |

The gate also passed three separate Spring consumer checks. Two deterministic regression tests now exercise the [previously variable branches](docs/CONCURRENCY.md#reproducing-the-branch-count-variation).

Open `backend/coverage-report/target/site/jacoco-aggregate/index.html` and `payment-sdk-java/target/site/jacoco/index.html` after verification. [Testing workflow](docs/TESTING.md) · [Strategy](docs/TEST_STRATEGY.md)

## Performance

How long does a caller wait after acceptance? The [Phase 7 benchmark](docs/BENCHMARK_RESULTS.md) ran 1, 5 and 10 clients on Windows 11, an Intel i5-1135G7 with eight logical processors, 31.65 GiB RAM, Java 21.0.11 and PostgreSQL 18.4. Each configuration seeded 1,000 historical payments on two wallets. The table shows **ten clients**, two rounds of ten journeys each. Latencies are milliseconds.

| Worker poll | Round | SDK calls/s | Journeys/s | Completion mean | P50 | P95 | P99 | Jobs/s | CPU cores |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,500 | 1 | 46.42 | 2.20 | 1152.50 | 1137.12 | 1231.45 | 1231.45 | 11.00 | 0.89 |
| 1,500 | 2 | 49.14 | 2.23 | 1225.71 | 1222.54 | 1251.58 | 1251.58 | 11.17 | 0.85 |
| 200 | 1 | 45.12 | 3.39 | 346.32 | 314.90 | 439.21 | 439.21 | 16.96 | 2.67 |
| 200 | 2 | 43.98 | 3.36 | 321.45 | 298.89 | 436.47 | 436.47 | 16.79 | 2.41 |

Shorter polling reduced completion time but raised CPU use and acceptance P95 from 18.77–22.02 to 39.46–42.04 ms. The default stays at 1,500 ms. With ten samples, nearest-rank P95 and P99 both select the maximum.

Across all client levels each configuration completed 60 journeys, 300 internal jobs and 210 signed deliveries with 0% SDK errors and no timeouts. Financial checks passed. Both comparisons include the wallet locking fix. These single-host results cannot establish production capacity. [Methodology](docs/PERFORMANCE.md) · [Tuning](docs/PERFORMANCE_TUNING.md)

## Contributing

Start with [contributor tasks](docs/CONTRIBUTOR_TASKS.md) or [support](SUPPORT.md). Follow the [code of conduct](CODE_OF_CONDUCT.md) and [private reporting policy](SECURITY.md).

Read [the contributor guide](CONTRIBUTING.md) and [developer workflow](docs/DEVELOPER_GUIDE.md). Start from current main. Suggested branches include `fix/refund-replay` and `docs/sdk-setup`. Use focused Conventional Commits, add regression tests and run the isolated checks above. Open a pull request describing the change, risks, migration impact and actual test results. Report reproducible issues with versions, sanitized logs and expected versus observed behavior. Follow [security guidance](SECURITY.md) for sensitive findings.

## Roadmap

See [priorities and open work](ROADMAP.md) and the [changelog](CHANGELOG.md).

| Stage | Scope |
|---|---|
| Complete | Simulated checkout, ledger, SDK, signed callbacks, isolated verification, local benchmarks and Windows onboarding and system design guides |
| In review | Manual verification workflows and quality gates |
| Planned | Hosted validation and distributed integration verification |
| Possible extensions | Cross-browser automation, multi-JVM recovery and sustained lock-contention measurements |

The shared database and process-local profile cache constrain scale-out. Direct service security, operational hardening and longer failure drills remain open. Use synthetic data only. This educational system provides no banking certification or compliance guarantee.

## Author and license

**Rutvik Dhami** · Senior Software Engineer · [GitHub](https://github.com/rutvikpatel15) · [LinkedIn](https://www.linkedin.com/in/rutvik-dhami-140359220/)

Released under the [MIT License](LICENSE).
