# Code quality and regression checks

## Run the checks

Use Windows PowerShell 5.1 from the repository root. Set JAVA_HOME to JDK 21. Use Maven, the existing PostgreSQL 18 binaries and installed frontend dependencies. The first test build may download ArchUnit 1.4.1 from Maven Central. It is test scope only.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
npm.cmd --prefix frontend run test
npm.cmd --prefix frontend run build
git diff --check
```

Do not substitute an existing application database. The runner creates an isolated cluster and verifies its identity before migrations. Use -BackendOnly to omit the live JVM and SDK. See [the execution history](../PROGRESS.md).

## Structural rules

The local [ArchUnit suite](../backend/local-backend/src/test/java/com/rutvik/payment/local/ArchitectureTest.java) imports compiled main classes. Tests and mocks are outside that directory.

1. REST controllers cannot access JDBC, JPA or repository beans.
2. Domain types depend only on the JDK and each other. Monetary and retry policies cannot depend on Spring, JDBC, networking or controller implementations.
3. PaymentProcessing stays independent of Spring, JDBC, webhook implementation and WalletController types.
4. Only PaymentProcessing may invoke PaymentRepository.post for transfers. Deposits have a separate clearing-account path.
5. Internal settlement and HTTP delivery must remain separate.
6. The local package graph, including the root package, must be acyclic.

The standalone [SDK bytecode test](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/SdkArchitectureTest.java) uses JDK jdeps and rejects Spring and local server references. It checks compiled dependencies, not dynamically loaded names. The architecture suite enforces specific boundaries. It cannot prove that arbitrary business logic has never been duplicated.

## Database review

A wallet GET formerly selected its owner and then read the full projection. It now reads one row and checks the owner before returning it. The same admin exception remains. Payment and refund inserts use RETURNING. Internal event insertion selects the source owner in the insert statement. These changes remove separate statements. No end-to-end latency improvement is claimed.

The isolated runner writes plan-owner.txt, plan-wallet.txt, plan-history.txt and plan-payments.txt under its ignored target/fixture-* directory. The queries use EXPLAIN (ANALYZE, BUFFERS) after the integration tests. Only generated rows are read. The final run on 2026-12-27 selected the first synthetic wallet by UUID.

| Statement | Observed plan | Single server execution |
|---|---|---:|
| Original separate owner projection | wallets_pkey index scan | 0.096 ms |
| Wallet projection used before and after | wallets_pkey index scan | 0.084 ms |
| Transfer history | Sequential scan of 41 rows, 3 matched, quicksort | 0.134 ms |
| Outgoing payments | idx_payment_source_time and incremental sort, 0 matched | 0.073 ms |

These timings come from one small sample. They omit round trips, authentication and HTTP. Do not add the timings or treat the empty payment result as a throughput benchmark. No migration was justified. Existing source and incoming transfer indexes remain available. Pagination retains timestamp and UUID ordering and long offsets.

The webhook claim joins subscription and event once. History and attempts still use an explicit owner lookup followed by one bounded query. There is no query per listed row in those paths. The worker holds no DB connection through receiver I/O. Scheduled reconciliation still aggregates the full ledger. The queue gauges still count retained rows at scrape time.

## Review checklist

* Verify existing replay outcomes, lock order and rollback before changing payment code. A key lookup after the refundable-state check would break successful replay after a full refund.
* Keep the HTTP request UUID distinct from the payment correlation UUID. Never add either ID as a metric tag. Existing metric dimensions use bounded outcomes and statuses.
* Log exception classes and approved identifiers only. Do not log JWTs, keys, request bodies, receiver responses or raw SQL errors. Security-filter failures can have different bodies from MVC advice.
* Keep timestamps and monetary values compatible with the SDK and frontend. A change in the database projection may require an OpenAPI schema update.
* Verify expired claims, interruption and recovery with the isolated receiver. A successful webhook response cannot guarantee exactly-once receiver effects.
* Investigate frontend bundle size separately. Vite reported a 925.47 kB minified JavaScript chunk and ignored two dependency annotations in the Phase 5 build.

## Remaining debt

WalletService still contains wallet, beneficiary and reporting queries. PaymentRepository handles disputes and postings. Some public controller records are used as shared contract types. Several successful responses are still JDBC maps with explicit schemas. There is no distributed tracing backend, automatic webhook retention or broad cross-service architecture suite. Changes to these areas should preserve the tested public contracts.
