# Implementation log

2026-12-27

1. Static repository audit recorded in PROJECT_AUDIT.md. No database operations. Runtime and coverage checks pending.
2. Standalone payment-sdk-java 0.1.0-SNAPSHOT implemented for local v1. Includes typed Java 21 HTTP client, error types, idempotent submission retries, loopback tests, README and compiled example. No live account, database, publication or Git write used.

## Verification checkpoint

Windows 11, JDK 21.0.11, Maven 3.9.16. Offline plugin resolution initially failed for resources and Surefire. Pinned compatible versions and reran successfully. Counts below are distinct tests, excluding repeat runs.

| Suite | Executed | Passed | Failed/errors | Skipped | JaCoCo lines |
|---|---:|---:|---:|---:|---:|
| SDK | 8 | 8 | 0 | 0 | 122/134 |
| Local backend without integration | 16 | 16 | 0 | 0 | 90/487 |
| Wallet service without integration | 5 | 5 | 0 | 0 | 38/100 |
| Frontend | 12 | 12 | 0 | 0 | unavailable |

All backend reactor modules verified with integration tests filtered out. The two integration classes were not selected and do not count as skipped. Pre-existing aggregate JaCoCo data contained older sessions. Use the individual modules' target/site/jacoco/index.html reports from the separate run below. Frontend production build succeeded with a large chunk warning. PowerShell scripts passed syntax parsing only. Reviewed new file inventory and scanned for common key/token patterns. No matches found.

```powershell
mvn -o -f payment-sdk-java/pom.xml verify
mvn -o -f backend/pom.xml verify "-Dtest=!*IntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false"
mvn -o -f backend/pom.xml -pl local-backend,services/wallet-service test jacoco:report "-Dtest=!*IntegrationTest" '-Djacoco.destFile=${project.build.directory}/unit-current.exec' '-Djacoco.dataFile=${project.build.directory}/unit-current.exec' "-Djacoco.append=false"
npm.cmd --prefix frontend run test
npm.cmd --prefix frontend run build
```

## Phase 3 verification workflow

Run from the repository root in a clean shell with JAVA_HOME pointing to JDK 21, Maven on PATH and local PostgreSQL 18 binaries. Use a dedicated PowerShell process so environment variables are discarded on exit.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
```

Use -PgBin to specify another PostgreSQL 18 bin directory. Use -BackendOnly to omit the live API and SDK checks. The earlier database-free commands above reproduce only the Phase 2 baseline.

* The runner creates a new SCRAM-protected cluster under a unique target directory, binds loopback on an ephemeral port and verifies server version, port and data directory. It creates digital_payment_test_db and wallet_fixture only on that cluster. No running local database or Docker is required. Do not point tests at a pre-existing application database.
* The test profile delays scheduled polling for deterministic worker tests. The separate live JVM uses the same isolated local test database with polling enabled and an ephemeral API port. The runner checks listener ownership before the SDK uses it. On Windows the Oracle launcher can fork a different PID, so the runner uses JAVA_HOME directly.
* Normal cleanup terminates the test JVM, stops the disposable server and removes its verified data directory. Diagnostics remain under target/fixture-* and are ignored by Git. Tests use synthetic identities and simulated balances. The optional load factory stays disabled.
* Local Flyway migrations 1, 3, 4 and 5 and wallet migrations 1 and 2 ran successfully. The bundled Flyway version warns that PostgreSQL 18.4 is newer than its tested support range. No migration scripts changed.
* See [PROJECT_AUDIT.md](PROJECT_AUDIT.md) for the settlement decline boundary, reconciliation correction and terminal dead-letter behavior. Requeue in these tests is a fixture operation. The existing application has no new retry endpoint.

### Phase 3 complete — 2026-12-27

Final isolated run on port 55461, Windows PowerShell 5.1, JDK 21, Spring Boot 3.5.16, Maven and PostgreSQL 18.4. All ten backend reactor entries and the standalone SDK passed verify. The test application and database stopped and the temporary cluster data was removed. No existing application data or port configuration changed.

| Suite | Executed | Passed | Failed/errors | Skipped |
|---|---:|---:|---:|---:|
| Backend unit and MVC | 21 | 21 | 0 | 0 |
| WalletLocalIntegrationTest | 14 | 14 | 0 | 0 |
| PostingIntegrationTest | 13 | 13 | 0 | 0 |
| ConcurrentTransferIntegrationTest | 2 | 2 | 0 | 0 |
| SDK mock HTTP | 8 | 8 | 0 | 0 |
| SDK live and OpenAPI | 2 | 2 | 0 | 0 |
| Total | 60 | 60 | 0 | 0 |

Fresh JaCoCo line counts with append disabled and Phase 2 unit-only files kept outside the aggregate input pattern.

| Report | Lines | Coverage |
|---|---:|---:|
| Local backend | 468/487 | 96.10% |
| Wallet service | 93/100 | 93.00% |
| SDK | 127/134 | 94.78% |
| Backend aggregate, including other services | 561/771 | 72.76% |

Local MoneyPolicy covered 12/12 lines, PaymentRepository 33/33, WalletService 150/153 and LocalEvents 36/37. The distributed WalletService covered 54/54. Individual reports are in each module's target/site/jacoco directory. The backend aggregate is in backend/coverage-report/target/site/jacoco-aggregate. No new class exclusions.

The live SDK test registered synthetic users, logged in, refreshed a token, checked wallet ownership, transferred funds, replayed a keyed submission, polled through completion, read histories and PDF bytes, reversed 3.25 then 6.75 of 10.00 and verified the final balance. Wallet creation and funding used the fixture HTTP helper. OpenAPI checks covered SDK paths and verbs, submission status, key parameter, payment request fields and PDF media type. Dynamic map responses were checked through the exercised workflows. No SDK contract change was needed.

No frontend, performance, CI or production deployment claims for this phase. Phase 4 has not started.

## Phase 4 complete — reliable webhooks

The isolated verification command above now checks V6, reserves a separate receiver port, enables the exact loopback URL only under the test profile and runs the signed SDK journey. No new infrastructure is required. See [webhook usage](docs/WEBHOOKS.md), [security](docs/WEBHOOK_SECURITY.md) and [recovery](docs/WEBHOOK_RECOVERY.md).

Final run on 2026-12-27 used PostgreSQL 18.4 on temporary port 56901. Local Flyway applied 1, 3, 4, 5 and 6. The wallet fixture applied 1 and 2. Maven verified all ten backend reactor entries and the standalone SDK. The temporary application stopped, PostgreSQL reported server stopped and no fixture data directories remained.

| Final suite | Executed | Passed | Failed/errors | Skipped |
|---|---:|---:|---:|---:|
| Existing backend unit, MVC and integration | 50 | 50 | 0 | 0 |
| Existing SDK mock and live | 10 | 10 | 0 | 0 |
| WebhookIntegrationTest | 11 | 11 | 0 | 0 |
| WebhookSecurityTest and WebhookWorkerTest | 6 | 6 | 0 | 0 |
| WebhookVerifierTest | 3 | 3 | 0 | 0 |
| LivePaymentTest signed webhook journey | 1 | 1 | 0 | 0 |
| Total | 81 | 81 | 0 | 0 |

An earlier run failed during interrupted delivery because an interrupted virtual thread closed its JDBC socket. Interrupt restoration now follows attempt completion. The regression case passed on both subsequent runs. The first complete run had 77 tests. Four more tests were added for repeated refund events, network failure, destination revalidation and worker shutdown. Counts above are from the final run only.

| Fresh JaCoCo report | Covered / total lines | Coverage |
|---|---:|---:|
| Backend webhook package | 200 / 206 | 97.09% |
| Local backend including webhooks | 668 / 693 | 96.39% |
| Wallet service | 93 / 100 | 93.00% |
| SDK | 172 / 181 | 95.03% |
| Aggregate backend | 761 / 977 | 77.89% |

No coverage exclusions were added. SQL is exercised by PostgreSQL tests and is outside Java line counters. The live receiver accepted ten distinct events and suppressed a duplicate after a 503. Rotation produced an expected 401 followed by authenticated manual recovery. Live assertions checked OpenAPI paths, other-owner denial, lifecycle correlation and the final simulated balance. Cancellation was checked in the database integration suite. Network verification used loopback only. No external HTTPS, frontend, CI, load or deployment verification is claimed. Phase 5 has not started.

## Phase 5 complete — 2026-12-27

Before production edits, 70 backend tests passed with characterization coverage of non-pending notification topics, existing error responses and replay after a complete reversal. The final run used the same isolated workflow with additional tests and read-only query plans. See [architecture](docs/ARCHITECTURE.md), [decisions](docs/ARCHITECTURE_DECISIONS.md), [SOLID examples](docs/SOLID_PRINCIPLES.md), [patterns](docs/DESIGN_PATTERNS.md) and [quality checks](docs/CODE_QUALITY.md).

* Extracted PaymentProcessing, Movement and PaymentState. Kept transaction ownership on WalletService and guarded repository transitions. Consolidated replay checks and reduced separate SQL statements.
* Split webhook management, sending and retry decisions. Preserved the subscription DTOs, V6 event triggers, independent claim/finish transactions and interruption recovery.
* Added request UUID propagation, structured error and delivery metadata, typed error responses, explicit OpenAPI projections and test-only ArchUnit rules. Added a standalone SDK jdeps check.

### Final verification

Windows PowerShell 5.1, Maven, Java 21, Spring Boot 3.5.16 and temporary PostgreSQL 18 on port 62025. All ten backend reactor entries and the standalone SDK passed verify. Local Flyway versions 1, 3, 4, 5 and 6 and wallet versions 1 and 2 succeeded. The script stopped the live test JVM and server. No fixture data directories remained. No applied migration changed.

| Suite | Executed | Passed | Failed/errors | Skipped |
|---|---:|---:|---:|---:|
| Local backend | 76 | 76 | 0 | 0 |
| Wallet service | 7 | 7 | 0 | 0 |
| SDK including live integration | 15 | 15 | 0 | 0 |
| Java total | 98 | 98 | 0 | 0 |
| Frontend Vitest | 12 | 12 | 0 | 0 |

The Java total includes all 81 previous tests and 17 additional tests. The additions are six ArchUnit rules, one SDK architecture test, five contract tests, two payment policy tests, two database posting tests and one retry decision test. Previous runs are not added to these totals. Live checks included the payment submission response schema, asynchronous settlement, authenticated SDK operations and signed receiver retries. Expected failure-injection logs were observed. Frontend TypeScript and Vite production build passed with the existing Zod annotation and large chunk warnings. git diff --check passed with a line-ending warning on the previously edited wallet integration test.

| JaCoCo scope | Phase 4 | Phase 5 | Covered / total |
|---|---:|---:|---:|
| Local backend | 96.39% | 96.89% | 779 / 804 |
| Wallet service | 93.00% | 93.00% | 93 / 100 |
| SDK | 95.03% | 95.14% | 176 / 185 |
| Local webhook package | 97.09% | 97.44% | 228 / 234 |
| Backend aggregate | 77.89% | 80.15% | 872 / 1088 |

No JaCoCo exclusions changed. No Git writes, publication or deployment. Phase 6 has not started.


## Phase 6 complete — 2026-12-27

| Suite | Phase 5 | Final passed |
|---|---:|---:|
| Backend | 83 | 117 |
| Independent SDK | 15 | 18 |
| Java total | 98 | 135 |
| Frontend | 12 | 17 |
| Combined | 110 | 152 |

Zero failures, errors or skips in the final run. The seven architecture checks are included. The isolated PowerShell workflow passed three times as the suite grew, using ports 57373, 64691 and 53020. All three data directories were removed. Local migration versions were 1, 3, 4, 5 and 6. The wallet fixture applied 1 and 2. The second and third runs both exercised the new opposing transfer and subscription races. Vitest, TypeScript and the Vite build passed. Zod annotation and large bundle warnings remain.

New suites include GatewayTest, SessionTest, ProfileContractTest, OutboxRecoveryTest, PaymentBoundaryTest, ReconciliationTest, NotificationDeliveryTest and Dashboard.test.tsx. Expanded WalletServiceTest, PostingIntegrationTest, WebhookIntegrationTest, WebhookSecurityTest, PaymentClientTest and LivePaymentTest. The frontend exposes the existing provider-wrapped application for jsdom. No additional dependencies were needed.

Backend line coverage rose from 872/1088 (80.15%) to 1036/1090 (95.05%). Branches reached 471/535 (88.04%). SDK lines remained at 176/185. See [coverage](docs/TEST_COVERAGE.md), [strategy](docs/TEST_STRATEGY.md), [verification](docs/TESTING.md) and [defects and limitations](PROJECT_AUDIT.md). Phase 7 has not started.


## Phase 7 complete — isolated performance measurements

Before Phase 7 the 68 pending files through Phase 6 were committed in nine local commits ending at c086da4. The tree and index were clean. No push was performed.

The first five-client pilot failed with a PostgreSQL lock cycle. The wallet lock correction and a new bounded regression test are described in [the audit](PROJECT_AUDIT.md). With the correction in place, two isolated comparisons completed 120 financial journeys across 1, 5 and 10 clients with no failed SDK calls or timeouts. A separate shared-wallet smoke recovered five expired jobs and a simulated receiver 503. All five Phase 7 database data directories were removed, including the failed pilot and final verification fixture.

Final regression passed 118 backend, 18 independent SDK and 17 frontend tests, 153 in total including all previous 152. The production frontend build passed with the existing bundle warning. Backend line coverage was 1036/1090 (95.05%), branches 476/535 (88.97%), methods 450/509 (88.41%) and classes 98/111 (88.29%). Local, wallet, webhook and SDK line coverage remained 96.89%, 98.04%, 97.44% and 95.14%. Benchmark runs were separate from regression coverage.

See [commands](docs/PERFORMANCE.md), [measurements](docs/BENCHMARK_RESULTS.md), [tuning](docs/PERFORMANCE_TUNING.md), [database evidence](docs/DATABASE_OPTIMIZATION.md) and [limitations](docs/SCALABILITY.md). Phase 8 has not started.


## Phase 8 — Developer onboarding

Verified main at cd8be0a against origin/main before changes. Added the [quick start](QUICK_START.md), [developer index](docs/README.md), Windows menu, disposable demo, live API contract checks, Postman workflows and standalone Java and Spring examples.

Windows isolated verification passed 119 backend, 20 SDK and 17 frontend tests (156 total, previously 153). Frontend production build passed. Separate Spring example checks passed 3/3. Aggregate JaCoCo lines 1103/1157 (95.33%), branches 537/600 (89.50%). Local backend 97.13%, wallet 98.04%, webhook 97.44%, SDK 95.14% line coverage.

A clean copy without .env or node_modules ran start-demo.bat -Smoke -Examples in 120.1 seconds including shutdown, with installed tools and cached dependencies. This excludes cloning, prerequisite installation and removal of the temporary checkout. Cleanup verified.


## Phase 9 — Repository presentation

Verified the four Phase 8 commits on origin/main at 9172394. Updated the [project overview](README.md), [architecture walkthrough](docs/PAYMENT_FLOWS.md) and [screen gallery](docs/GALLERY.md). No runtime or build configuration changes.

Fresh isolated Maven verification passed 119 backend and 20 SDK tests. Vitest passed 17 tests and the production build succeeded. Total 156. JaCoCo backend lines 1103/1157 (95.33%), branches 533/600 (88.83%). SDK lines 176/185 (95.14%). The README Java example compiled on Java 21. The local Maven SDK installation used -DskipTests after isolated verification.

Rendered eleven diagrams with Mermaid 11.12.0 in Edge. Captured five 1440 × 900 images of the disposable customer demo. Reused Phase 7 measurements with mean completion times from saved CSV samples.


## Phase 10 — System design

Verified main and origin/main at cda68f2 before editing. Added [system design guides](docs/README.md#system-design), a migration-derived inventory, concurrency and recovery flows, a hypothetical capacity model, 12 decision records and interview walkthroughs. No runtime or test changes.

Two isolated Java runs each passed 119 backend and 20 SDK tests. The 17 frontend tests and production build passed. Total 156 distinct regression tests. Aggregate lines stayed at 1103/1157 (95.33%). Aggregate branches were 538/600 then 533/600. See [line-level analysis](docs/CONCURRENCY.md#reproducing-the-branch-count-variation).


## Phase 11 — Contribution infrastructure

Verified a clean main synchronized with origin/main at ce0749b before editing. Added [community guidance](docs/README.md#community), 13 scoped contributor tasks, four GitHub issue forms, a PR checklist, owner routing and monthly dependency update configuration. No remote changes were made.

Windows isolated verification passed 119 backend and 20 SDK tests including seven architecture checks. All 17 React tests passed, for 156 total. The frontend build passed with a 925.54 kB minified entry chunk warning. Backend JaCoCo covered 1103/1157 lines (95.33%) and 538/600 branches (89.67%). PostgreSQL shut down and no fixture data directory remained.


## Phase 12 — Manual CI and local quality gates

Verified main and origin/main at 95d1e68. Replaced automatic Actions triggers with three [manual entry points](docs/GITHUB_ACTIONS.md). Local verification accepts uncommitted changes. The dispatch helper requires a clean synchronized main before and after the full local gate. No remote workflow was requested.

The Windows gate passed 121 backend, 20 standalone SDK and 17 React regression tests (158 total), plus three Spring consumer checks. Backend lines 1103/1157 (95.33%) and branches 538/600 (89.67%). SDK lines 176/185 (95.14%). Frontend build passed with a 925,536-byte JavaScript bundle. The release packaging helper produced two JARs and a frontend archive with independently checked SHA-256 digests. Hosted runner setup and release clean build remain unverified.

## Phase 13 — Flow frontend

Implemented the responsive [customer workspace](docs/FRONTEND.md), payment review and settlement tracking, keyboard refund dialog, webhook controls, theme and lazy chart loading. See the [gallery](docs/GALLERY.md) and [paired measurements](docs/FRONTEND_PERFORMANCE.md).

Local verify-before-ci passed 23 checks. The regression suite rose from 158 to 167 passing tests (121 backend, 20 SDK, 26 React), plus three separate Spring checks. Backend line coverage remained 95.33%, branch coverage 89.67% and SDK line coverage 95.14%. Frontend V8 measured 74.98% lines and 76.16% branches. No remote workflow was dispatched.

## Phase 14 — Local release engineering

Started from synchronized d9d51c9. The [release rehearsal](docs/RELEASE.md) now checks six payloads, a manifest and seven SHA-256 digests. The SDK distribution profile attaches sources and Javadoc. A temporary Maven consumer verifies the packaged SDK without a preinstalled SDK or application implementation sources.

Local verification passed all 23 gates with 141 Java tests including 20 SDK tests and 26 React tests. Three Spring example checks ran separately. Two successful rehearsals each passed one standalone consumer test and three packaged Spring checks. Backend lines 95.33%, branches 89.67%, SDK lines 95.14%, React lines 74.98% and branches 76.16%. No remote action, publication or tag. See [remaining release gates](docs/RELEASE_CHECKLIST.md).

## Phase 15A — Payment recovery and maintenance

V7 adds server-side checkout recovery and an index for paged refunds. Customers can review committed refunds and delete saved beneficiaries. Edge recovered a lost acceptance response after reload with one submission. Admin and customer checks used disposable PostgreSQL.

All 23 local gates passed with 124 backend, 20 SDK and 42 React tests. Backend lines reached 95.35%, branches 89.54%, SDK lines 95.19% and Vitest 4 lines 86.11%. The production entry measured 461.00 kB. Local rehearsal passed one standalone and three Spring consumer checks. No publication.

## Phase 15B — Checkout safety and contributor onboarding

Started from synchronized dd1274d. Added V8, explicit checkout retirement, stale submission tests, expanded Java merchant example, contributor task triage and updated maintenance evidence. The Windows isolated run passed 125 backend, 20 SDK and 43 React tests. All 23 gates passed. Backend line coverage was 95.41%, SDK 95.19% and frontend 85.92%. Initial JavaScript measured 461.00 kB. The separate release rehearsal passed the packaged checkout and three Spring checks with seven verified checksums. No release or remote workflow was initiated.
