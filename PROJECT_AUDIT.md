# Digital Payment System audit

Static baseline, 2026-12-27, before SDK work. The tracked tree was clean. The initial findings below are followed by corrections and executed Phase 3 checks.

## What exists

* The Java 21 / Spring Boot 3.5.16 reactor contains the local JDBC application, gateway, auth, user, wallet, payment, ledger and notification services and aggregate coverage. Local mode runs without the distributed stack. Keep these deployment paths separate. For example, the local payment list is an array and the service returns a Spring Page. The service refund route lacks the local partial refund contract.
* Local SecurityConfiguration permits registration, login, refresh, preflight, health and API docs. Admin routes require ADMIN. WalletService checks ownership with an admin override. AuthService manages refresh sessions. ApiErrors maps validation and argument errors to 400, conflicts to 409 and missing rows to 404. Security filter failures can bypass this JSON shape.
* Local Flyway V1 creates accounts, wallet balances, transfers, ledger, payments and outbox. V3 extends delivery, V4 replaces refund uniqueness with payment and request key uniqueness, V5 adds disputes. Keep applied migrations immutable. Separate service migrations and database provisioning scripts have different scopes.
* Deposits and direct transfers use advisory key locks. Payment creation stores PENDING and queues work. Settlement locks the payment, skips terminal rows and uses ordered wallet locks and a fresh spend query. Signed ledger movements and both wallet projections share a transaction. Refunds lock the payment and reverse the remaining or requested value. Dispute approval can reverse a remainder. Scheduled reconciliation compares wallet and ledger sums.
* LocalEvents uses claim tokens, expiring leases, retry delay with jitter, six-attempt dead lettering and successful job pruning. Internal delivery and Kafka notification consumption are separate from signed HTTP webhooks, which are absent.
* React has local and full modes, dashboard, wallet forms, statement, management and reconciliation. AuthPanel and validation have tests. Local batch launchers delegate to PowerShell and local-common.ps1. PostgreSQL 18 uses 5435, API 8181 and UI 5181. Keep the test database isolated from local data.
* CI runs Maven verify against PostgreSQL and frontend lint, tests and build. Existing workflow, integration, money policy and service tests cover concurrent spend, duplicate transfers, terminal redelivery, lease recovery, disputes and authorization. Existing Postman, smoke, load, design and setup material is a base for further verification.

## Prioritized changes and verification

1. **Contract isolation.** No independent JVM client. Target local v1, preserve distinct casing of request and SQL response fields and test retries against loopback. Document differences between modes. Add live contract checks on disposable fixtures later.
2. **Posting safety.** WalletService.settle catches IllegalStateException around the transfer. Narrow declines to expected pre-write policy failures so a future post-write exception cannot commit partial work. Inject failure after the first update and verify both balances, ledger and outbox roll back. Race equal and conflicting payment keys, cancellation versus settlement and overlapping refunds. Deposit replay omits created_at from its lookup. Direct transfer prefixes the supplied key before length validation. Test blank and boundary keys.
3. **Recovery.** Dead lettering marks pending payments FAILED while settlement skips terminal states. Verify operator replay semantics before promising recovery. Add durable signed webhook delivery with independent attempt history and destination controls. Test stale claims and duplicate delivery.
4. **Read correctness and cost.** Local manual reconciliation already used REPEATABLE_READ for its separate reads. The wallet service used the default isolation. Include wallet_balances in local reconciliation. History orders by timestamp alone and payment offset multiplies ints. Add stable ID ordering and long offsets. Measure source/time, incoming and account/time indexes with EXPLAIN on synthetic data. Inspect repeated owner lookups and full scheduled ledger scans before adding indexes or caching.
5. **Maintainability.** WalletService mixes SQL, reporting, authorization, document rendering and commands. Move touched SQL into PaymentRepository incrementally. Transfer and payment request shapes duplicate constraints. Keep public routes stable. Compare local and service rules with contract fixtures before sharing code.
6. **Release evidence.** Add expired-token, mismatch, frontend payment/refund and recovery tests. Recompute JaCoCo and benchmark percentiles with post-run ledger assertions. Existing reports are historical. Extend CI for SDK, dependency review, documentation, static checks and artifact preparation. Consolidate overlapping HLD, LLD and system design guides, add integration and recovery instructions, issue templates, ownership and release checks. Public adoption and release history require separate evidence.

## Phase 3 findings and decisions

* Only MoneyPolicy.Declined is a business rejection during settlement. Both insufficient funds and the daily limit are checked under the ordered wallet locks before posting. Unexpected exceptions escape the transactional service. The worker records failure in a separate transaction after rollback. An injected IllegalStateException after the real two-row journal write reproduced the risk boundary for settlement and reversal.
* Deposits and transfers now share checked projection updates and a single two-row journal insert. A missing balance row or unexpected journal row count aborts the transaction. Deposit replay includes the original timestamp. Direct keys were already validated before and after prefixing, so the effective 248-character limit stays unchanged.
* At READ COMMITTED, transaction-scoped advisory locks serialize payment intents. The payment row serializes capture and reversals. Deterministic wallet locking and the post-lock spend query remain in place. Tests race matching and conflicting submissions, repeated capture, cancellation, overlapping partial refunds and remaining-balance refunds.
* Local reconciliation compares wallet, available balance and ledger in one SQL statement. Scheduled and admin checks share the same aggregate. Missing projections count as mismatches. The wallet service uses a repeatable snapshot. Local offset calculations use long arithmetic. The JPA ledger rejects offsets outside its integer range. Equal timestamps use an ID tie breaker. Offset pagination can still shift across separate requests.
* A recovered job may deliver a terminal payment notification. It cannot reopen FAILED or repeat COMPLETED. Tests exercise an actual worker interruption, rollback, retry, lease expiry, the sixth failure and explicit fixture-only requeue. There is no new production operator endpoint. New payment attempts after terminal failure require a fresh intent.
* See [the verification log](PROGRESS.md) for measured coverage and environment details. Keep future HTTP webhooks separate from internal delivery. Index benchmarking and broader architecture work remain outside this phase.

## Phase 4 findings and decisions

* V6 adds a dedicated HTTP outbox. Row triggers include failures written by the internal worker on retry exhaustion and refunds performed through dispute resolution. Payment events belong to the source wallet owner. A completed direct transfer emits one transfer event. Internal movements use payment and refund events instead. Event type and occurrence ID are unique. Each refund has its own occurrence even when the payment remains PARTIALLY_REFUNDED.
* An event and its enabled subscriptions' delivery rows commit with the financial command. Separate worker transactions claim and finish delivery around an HTTP call. Claim tokens fence stale acknowledgements. The attempt journal distinguishes receiver response, timeout, interruption, network error, blocked URL and expired lease. The first interruption test revealed a JDBC socket failure. Restoring interruption after the completion transaction resolved it.
* Management checks JWT subject ownership. Destinations must be explicitly allowed both at configuration and dispatch. The production policy requires public IPv4 literals and TLS with an IP-valid certificate. The demonstration requires explicit test-only loopback settings. No sensitive payloads or response bodies are written to attempt logs. A dedicated environment key derives per-subscription credentials from random versions.
* Delivery is at least once, unordered and bounded by the retry policy. Receiver effects require a durable deduplication transaction outside the example. Disabling skips new fan-out and pauses pending work. Replacement redirects outstanding work to the new endpoint and rotates the key. Deletion removes delivery and attempt history. In-flight requests can still complete.
* Remaining operational considerations include event retention, database gauge cost, coordinating master-key replacement across receivers and testing real external TLS solely in a separately authorized environment. The demo is intentionally loopback only. The local backend owns this implementation. The distributed services remain unchanged.

## Phase 5 architecture review

* WalletService mixed transaction boundaries with inline posting, duplicate replay comparisons and SQL. Its public transaction methods remain. PaymentProcessing now coordinates captures, direct transfers and refunds using PaymentRepository. Movement compares monetary identity without BigDecimal scale sensitivity. PaymentState centralizes refund eligibility and cumulative amounts. Guarded writes reject stale completion or decline. Lock order and the terminal notification contract are covered by tests.
* WebhookController previously accessed JDBC directly. WebhookSubscriptions now owns the management SQL. WebhookWorker delegates signing and transport to WebhookSender and decisions to WebhookRetryPolicy. WebhookOutbox still owns durable claims. The worker and sender never call settlement. The scheduling and shutdown entry points now serialize submissions against executor close.
* Error maps duplicated response assembly. ApiErrors.Failure preserves the public fields, while malformed inputs get a stable validation response. CorrelationFilter scopes UUID request IDs in MDC. The SDK reuses a request UUID across retries. Logging uses bounded metadata and no new metric labels. The existing security policy, webhook signatures and HMAC verification remain unchanged.
* The controller storage, policy independence, posting path and package dependency rules pass. No package cycle was detected in the local application. The SDK bytecode check found no Spring or local server reference. These checks do not prove absence of all class-level cycles or duplicated code across distributed modules.
* The wallet read no longer looks up ownership in a second query. Payment and refund inserts return their rows and internal event creation resolves ownership in SQL. The small isolated fixture showed no justification for additional indexes. See [query evidence and remaining debt](docs/CODE_QUALITY.md). The full ledger aggregate, delivery metrics count queries, public map projections, nested transport records and the remaining wallet/reporting SQL deserve continued review.


## Phase 6 findings

The initial aggregate missed 216 lines. Auth and payment accounted for 112, with another 72 across gateway, user, ledger and notifications. Prioritize behavior in these six unexecuted modules ahead of bootstrap code. See [test strategy](docs/TEST_STRATEGY.md) and [coverage](docs/TEST_COVERAGE.md).

* Distributed PaymentService accepted a decoded wallet receipt with a missing ID. Capture now requires reconciliation on this uncertain outcome. Refund throws before changing the completed payment and keeps the same reversal key for a retry. PaymentBoundaryTest covers both transitions.
* Distributed OutboxPublisher wrapped InterruptedException without restoring interruption. The fix preserves the flag and propagates the failure. OutboxRecoveryTest verifies the event is marked only after a successful retry.
* Authorization depends on deployment boundaries. Several distributed service filter chains permit all requests. Gateway role checks do not establish ownership at those downstream endpoints. Local ownership checks run separately. Keep internal service listeners private.
* Distributed refresh rotation currently uses a repository lookup without an explicit row lock. Sequential rotation is covered. Simultaneous use against a distributed auth database remains unverified. The local implementation uses a locking read.
* No broker, external webhook destination or production account was used. Flyway warns that the installed release has tested support through PostgreSQL 17. Migration checks ran on isolated PostgreSQL 18.


## Phase 7 performance audit

The initial five-client pilot exposed a database deadlock during payment acceptance. The PostgreSQL trace showed a foreign-key KEY SHARE lock conflicting with wallet FOR UPDATE. PaymentRepository.lockFunds now uses FOR NO KEY UPDATE while retaining sorted UUID locking and the separate daily-spend read. A bounded regression test holds a destination key-share lock and verifies that a real posting commits with balanced journal entries. See [database plans](docs/DATABASE_OPTIMIZATION.md).

Two fresh 1,000-payment fixtures compared internal polling at 1,500 and 200 ms after the lock correction. The faster schedule reduced completion latency but increased CPU and acceptance latency at ten clients. The four-connection pool reached eight sampled waiters. No global pool, index, migration, startup or scheduler default changes were warranted. See [results](docs/BENCHMARK_RESULTS.md) and [tuning](docs/PERFORMANCE_TUNING.md).

The test-only Maven profile compiles SDK sources for a loopback client against the embedded server. It makes no changes to the SDK artifact. Only 1, 5 and 10 clients were exercised. Larger datasets and high concurrency remain opt-in and unverified. See [scope](docs/SCALABILITY.md).


## Phase 8 — Onboarding verification

The gateway collection and machine-specific report paths made the local backend difficult to reproduce. Local startup also needed explicit occupied-port handling and configuration checks. The Windows launcher now preserves existing configuration and refuses conflicting listeners. The disposable workflow uses temporary loopback ports, generated credentials and isolated PostgreSQL 18. The simulated journey verified settlement, refunds, history, receipt and reconciliation. Manual demo stop and automatic cleanup passed.

Validated 53 Postman request definitions against the 47 live local operations and checked script syntax. Verified the SDK lifecycle and Spring consumer separately. Regression and coverage figures appear in [progress](PROGRESS.md). Persistent database provisioning was deliberately excluded. Postman runtime, browser interaction, curl and Linux/macOS setup remain unverified.


## Phase 9 — Presentation evidence and scope

The previous README directed Postman users to the gateway. The current collection targets the local API. The new overview separates the single-JVM path from optional service modules, labels coverage as a local snapshot and distinguishes API acceptance from payment completion.

The fresh local backend covered 405/458 branches. Aggregate coverage reached 533/600 branches versus 537/600 in Phase 8 with identical aggregate line counts. The cause of the branch variation is unconfirmed. All regression tests passed. No coverage settings changed.

The first demo health check timed out during parallel verification. A separate retry succeeded, including a browser payment and cleanup. The current screenshots cover customer flows. Historical receipt and administration images are labeled separately. GitHub-hosted rendering, live CI status, distributed end-to-end behavior and production throughput remain unverified.


## Phase 10 — System design and branch evidence

Reviewed five local and seven service Flyway migrations. The current local inventory has 24 application tables excluding Flyway history. Service migration histories remain separate. The design distinguishes atomic local posting, optional distributed modules and hypothetical operational capacity. No infrastructure was provisioned for the capacity model.

Both isolated runs passed. The four changing distributed wallet branch outcomes are tied to UUID ordering. A separate local refund eligibility branch also varied. The earlier 89.50% aggregate cannot be reconstructed conclusively from totals alone. See [concurrency evidence](docs/CONCURRENCY.md#reproducing-the-branch-count-variation). Line coverage remained 95.33% aggregate, 97.13% local, 98.04% wallet, 97.44% webhook and 95.14% SDK.


## Phase 11 — Community readiness

The existing CI runs backend and frontend checks. Standalone SDK verification remains a local responsibility. Retained the MIT license and attribution, editor settings, ignore rules and current dependency versions. Reviewed 11 Maven manifests, the frontend lockfile, GitHub Actions, eight Dockerfiles and Compose for update coverage. The owner rule uses the verified personal repository owner. Hosted behavior and private reporting settings require maintainer confirmation after merge.

The [readiness assessment](docs/OPEN_SOURCE_READINESS.md) distinguishes local verification from adoption evidence. The prior portfolio URL returned HTTP 404 and was removed from the README pending a verified replacement. External participation, production deployments and program selection remain unverified.


## Phase 12 — Verification boundary

The previous workflow subscribed to push and pull request events and omitted standalone SDK verification. The replacement workflows accept only manual dispatch and check the SHA before checkout. The [local gate](docs/QUALITY_GATES.md) cannot trigger Actions. The separate operator helper checks synchronization twice. Tested blocked and successful dispatch paths with mocks and a real dirty-tree refusal. A SHA input alone cannot attest to local testing by a user who dispatches directly from GitHub.

The Windows PowerShell wrapper now separates Maven stderr from process status and retains the child process handle. An interrupted development run left one temporary cluster, which was identified, stopped and removed. The successful final run cleaned up both isolated fixtures. No persistent database, production application code, coverage exclusions or Dependabot configuration changed. No GitHub-hosted run, deployment or package publication occurred.

## Phase 13 — Frontend verification

The previous wallet combined mutations and navigation in the entry module and used native prompts for refunds. Flow now separates authentication, workspace, payment actions, statements, operations and webhook management. Initial JS decreased from 925,536 to 460,946 bytes. All chunks total 911,766 bytes. The loaded chart library remains the largest deferred dependency.

The isolated Windows demo passed an Edge customer journey with synthetic recipients, a deposit, direct transfer, tracked payment, PDF download, refund via Enter and logout. No console errors or HTTP error responses were observed during the successful run. The temporary demo was stopped. [Accessibility checks](docs/ACCESSIBILITY.md) report the specific viewport and keyboard coverage. Administrative data and webhook changes were exercised with frontend mocks. No external deliveries were initiated.

All 23 local checks passed with 141 Java including SDK and 26 frontend tests, plus three separate Spring checks. TypeScript and production build passed. Frontend V8 coverage was 74.98% statements and lines, 76.16% branches and 60% functions. Backend JaCoCo measured 1,103/1,157 lines and 538/600 branches. The SDK covered 176/185 lines. CI entry points remain manual.

Follow-up work includes assistive technology testing, real administrator and local webhook lifecycle browser checks, cross-browser coverage and complete customer refund history if the API is extended. The API lacks beneficiary deletion. Uncertain submission retries retain the key while the dialog stays open.

## Phase 14 — Release readiness

| Severity | Evidence and disposition |
| --- | --- |
| Blocking external SDK publication | Group ownership and signing have no verified evidence. Retain 0.1.0-SNAPSHOT. See [publishing prerequisites](docs/SDK_PUBLISHING.md). |
| High | Nine npm audit entries in development dependencies, including two critical. JVM vulnerability scan and third-party notice review outstanding. See [inventory](docs/DEPENDENCIES.md). |
| High for real-money use | A closed payment dialog loses the retry key. Resolve uncertainty against authoritative history before any retry. The platform is a simulator. |
| Medium | The customer API does not provide a complete cumulative refund history. Admin and webhook UI mutations lack a full browser test against authorized local fixtures. |
| Resolved locally | SDK archives and POM, independent resolution, real packaged backend startup, checksums and portable frontend ZIP entry paths verified. The original Windows ZIP used backslashes. The new writer emits forward slashes. |

The packaged checkout verified client origin, rejected credentials, idempotent replay, ledger checks, refunds and receipt generation. The Spring checks included signed and unsigned events. The temporary repository and database were removed. Two local runs had identical digest lists. Each rebuilt the SDK twice. Backend and frontend build inputs were reused. Cross-host reproducibility, external package resolution and remote workflow execution remain unverified.

Baseline gates were retained and the minimum React count rose from 17 to 26. All 167 regression tests passed. Coverage was 1,103/1,157 backend lines, 538/600 branches, 176/185 SDK lines and 74.98% frontend lines.

## Phase 15A — Verification and release risks

An interruption test initially timed out behind older queued fixtures. Giving the test event priority and synchronizing on the worker restored deterministic execution on rerun. All 186 regression tests passed. See [dependency findings](docs/DEPENDENCIES.md) and [notice review](docs/THIRD_PARTY_NOTICES.md). Eleven Maven advisory matches and 22 license collection gaps require review before redistribution.

One tracked checkout per source wallet protects uncertain payment retries. Prepared intents require explicit retry. Separate browser restarts and simultaneous live tabs still need browser verification. Refund history covers committed records only. Webhook management remains owner-scoped.

## Phase 15B — Isolated verification

A disposable PostgreSQL 18 fixture delayed payment jobs for 15 seconds after seeding. Edge exercised beneficiary deletion and retired an unsubmitted checkout. Two tabs explicitly retried another preparation using one UUID. Both HTTP 202 responses were dropped after server acceptance. After closing and relaunching Edge and authenticating again, the payment remained pending. A reload and status check showed completion. The wallet moved from INR 95 to 87.50 once, then returned to 95 after refunds of 2.25, 1.25 and 4.00. Transaction history showed the payment amount and administrator reconciliation reported zero mismatches.

The browser registered, disabled, enabled, rotated and deleted a webhook and opened its delivery history and attempt details. The loopback receiver counted eight callbacks and returned 204. An invalid access token after revoking the refresh session required login. This tests rejection, not elapsed token lifetime. The optional browser harness ran from ignored local test files. It is outside the 188 regression tests. The generated OpenAPI document matched 58 Postman request definitions across 52 operations. Postman itself was not run.

Review [residual dependency issues](docs/DEPENDENCIES.md) and [attribution](docs/THIRD_PARTY_NOTICES.md) before packaging for distribution. Linux, macOS, other browser engines and independent external adoption remain unverified.
