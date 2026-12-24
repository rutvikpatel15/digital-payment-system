# Local mode interview guide
 
 ## How does the Windows runtime differ from the service modules?
 
 WalletService creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.
 
 ## How can a job survive JVM termination?
 
 LocalEvents.deliver dispatches two worker tasks by default, configurable through jobs.workers (1 to 3) and jobs.batch (1 to 100). Hikari limits the process to four connections. An UPDATE selects an eligible row with FOR UPDATE SKIP LOCKED, writes a random claim token and starts a 45-second lease. The handler locks the row again and checks the claim token and lease deadline inside the transaction covering the business effect, inbox insert and SUCCESS marker. A crash before commit leaves a lease that another poll can reclaim.
 
 A runtime failure schedules exponential backoff plus zero to three seconds of jitter. Attempt six moves the row to DEAD_LETTER. Inspect the admin queue and error_message before intervening. Successful rows age out after 30 days. Repeated delivery is possible. The unique notification event key and business record state protect repeat effects. A permanently failed notification needs manual review.
 
 ## Why combine virtual threads with a fixed executor?
 
 Virtual threads release carrier threads on many blocking calls. They do not increase connection capacity. The executor bounds outstanding worker tasks, and CompletableFuture.allOf waits for the group before scheduling another batch. Keep room for interactive requests in the four-connection pool.
 
 ## How would you investigate memory or GC pressure?
 
 Use the 384 MiB heap cap as a starting point. Compare retained heap after collections with allocation rates during the bounded load test. Check JDBC result sizes, Caffeine entries and pending tasks before changing JVM flags. Heap readings exclude native memory.
 
 ## How would you test duplicate submission?
 
 Reuse the same key concurrently and verify one committed reference. Repeat with a changed payload and require rejection. Compare the resulting database records after restart, including the outbox, rather than relying only on HTTP response counts.
 
 ## Optional service architecture questions
 
 The following historical questions refer to the service modules and proposed infrastructure. Their runtime assumptions differ from local-backend. For local behavior use the HLD and LLD above the service layer in the documentation index.
 
 # Interview preparation

These answers distinguish implemented behavior from planned architecture. The implemented core is `wallet-service`.

## 1. How does double spending prevention work?

WalletService.transfer locks both wallets before checking and updating balances. Wallet.debit rejects insufficient funds, and the wallets table also checks balance >= 0. This prevents two concurrent debits from spending the same available funds.

## 2. How does the ledger work?

Each transfer posts equal negative and positive LedgerEntry rows. A simulated deposit posts a wallet credit and a SYSTEM_CLEARING debit in the same PostgreSQL transaction. WalletService.isReconciled compares a wallet balance with its ledger sum.

## 3. How are duplicate payments prevented?

The transfer idempotency key is unique in PostgreSQL. Reusing a key with the same source, destination, and amount returns the prior transfer; a changed payload is rejected before a new mutation.

## 4. How should reconciliation work?

WalletService.isReconciled compares the ledger sum for a wallet with its authoritative balance. LedgerService calls that check and stores a ReconciliationRun. Scheduling and automated repair are not implemented.

## 5. Why split the repository into Maven modules?

The root pom owns dependency versions and lists service modules. Each service has a separate artifact, Dockerfile, and logical data store; the gateway routes to them. Deployment independence is designed in source but has not been runtime verified.

## 6. Why choose microservices?

Separate deployment and data ownership can help teams scale independently. This repository now contains behavior in each named service, including a gateway and cross-service calls. The trade-off is operational complexity and eventual consistency, which remain unverified in a running stack.

## 7. Why use Java 21?

Java 21 is an LTS release and supplies records and modern concurrency APIs. The DTOs use records. Virtual threads are not enabled because the current endpoint workload has not been measured for a benefit.

## 8. Why Spring Boot 3.5?

The requested Java 21 and Spring Cloud 2025.0 line are compatible with Boot 3.5. The root pom pins 3.5.16. The full Java 21 build passed.

## 9. Why Maven rather than Gradle?

Both repositories use Maven as requested. The root pom centralizes versions, and each service has its own pom and Spring Boot packaging plugin. Maven Wrapper scripts target Maven 3.9.16.

## 10. Why PostgreSQL?

The core service requires atomic row updates and uniqueness constraints. PostgreSQL supplies transactions, row locking, numeric precision, and check constraints. Flyway SQL expresses those invariants independently of Java validation.

## 11. Why BigDecimal for money?

Binary floating point cannot represent many decimal fractions exactly. The wallet entity and transfer DTO use BigDecimal, while PostgreSQL uses numeric(19,2). The service rejects values with more than two decimal places.

## 12. Why use Kafka?

WalletService writes an outbox row in the same transaction as a transfer or deposit. OutboxPublisher sends unpublished rows to Kafka, and WalletEventConsumer stores deduplicated simulated notifications.

## 13. Why use Redis?

Redis is suitable for short-lived cache or rate-limit state. It is provisioned in Compose but no business logic uses it yet. Financial balances and stock counts remain authoritative in PostgreSQL.

## 14. Why use MongoDB?

MongoDB is not needed for the payment system. PostgreSQL is authoritative for balances, ledger entries, auth accounts, payments, profiles, and notification records. The e-commerce repository uses MongoDB for its catalog.

## 15. What does the controller own?

The core controller maps HTTP requests, validates the request record, and delegates to the service. It does not implement transaction rules. The service owns invariants and transaction boundaries.

## 16. What does the repository own?

Spring Data repositories encapsulate storage access. The custom lockById query explicitly requests a pessimistic write lock, while ordinary reads use standard JpaRepository methods.

## 17. Why use Flyway?

The core schema is versioned under src/main/resources/db/migration. Flyway applies it on startup and Hibernate validates mappings rather than creating tables implicitly.

## 18. How is concurrency handled?

The service uses a transaction and a pessimistic row lock before changing the authoritative state. The entity also has a version field. Database check constraints provide a final guard against invalid persisted values.

## 19. What happens on transaction rollback?

JPA changes and any related inserts in the same database transaction roll back together. External side effects must not be executed before commit; this is one reason the payment flow stores an outbox row.

## 20. How are duplicate requests prevented?

The core request accepts an Idempotency-Key, looks for a previous result, and has a unique database constraint on that key. A retry can return the prior result. Different payloads must not reuse a key.

## 21. Why check idempotency twice?

The first lookup avoids unnecessary locking for completed requests. A second lookup after acquiring row locks handles a request that completed while the new request waited. The database unique constraint remains the ultimate race guard.

## 22. Why is a unique constraint still necessary?

Application checks alone can race across instances. A unique index is enforced by PostgreSQL regardless of the number of JVMs. If two requests race outside the same lock scope, one insert fails and rolls back.

## 23. What is the transaction isolation level?

The core mutation requests READ_COMMITTED isolation. It relies on explicit row locks and unique constraints for the relevant invariant rather than assuming serializable behavior for every transaction.

## 24. How should deadlocks be avoided?

The wallet transfer locks wallet rows in UUID order. A global ordering prevents opposite direction transfers from acquiring the same pair in reverse order. Database timeouts and retries still need integration tests.

## 25. How does the outbox pattern work?

WalletService writes the financial mutation and OutboxEvent in one transaction. OutboxPublisher polls with SKIP LOCKED, waits for Kafka acknowledgement, and marks rows published. NotificationService deduplicates redeliveries.

## 26. What does at-least-once delivery imply?

A publisher may send an event and crash before marking it published. The scheduled outbox relay can send it again. Notification consumers check a unique event key in PostgreSQL, so redelivery does not create a second notification record.

## 27. How would a dead letter queue work?

A Kafka consumer should retry transient errors with backoff and route exhausted messages to a dead letter topic with the original event metadata. This is an architectural next step, not a current feature.

## 28. How does the Saga pattern work?

A saga coordinates local transactions through events and compensations, such as releasing a reservation after payment failure. No distributed saga orchestration is implemented yet, so current transactions are local to the core service.

## 29. How are distributed transactions handled?

The implemented core avoids distributed writes. It commits a local PostgreSQL transaction. Future cross-service workflows should use outbox events and compensating actions rather than a global two-phase commit.

## 30. What is eventual consistency?

Notification records can lag the source transaction until the scheduled outbox relay publishes and Kafka delivers. The primary business API reads its own authoritative store; a notification query is eventually consistent.

## 31. How should cache invalidation work?

A cache key should be evicted or updated after the authoritative PostgreSQL transaction commits. The current payment code does not cache financial balances; Redis is available for future rate limiting and non-authoritative cache data.

## 32. How would horizontal scaling work?

Stateless service replicas can share PostgreSQL and Kafka. The row lock and unique key constraint remain effective across replicas. Capacity would still depend on database contention and connection pool sizing.

## 33. What is the main bottleneck?

Hot rows can serialize mutations, and PostgreSQL write throughput can limit the core path. This has not been benchmarked. A load test must identify actual contention before introducing sharding or queueing.

## 34. How are database queries optimized?

The migrations index the idempotency and lookup paths. Query plans should be inspected with EXPLAIN ANALYZE under realistic data volumes; that measurement has not been performed.

## 35. Why validate at multiple layers?

DTO annotations reject malformed HTTP input, service checks protect calls from other Java code, and database constraints protect persisted state across all writers. Each layer addresses a different failure mode.

## 36. How are errors returned?

The core exception handler maps illegal argument and state errors to a JSON error response. It needs refinement into stable error codes and distinct status codes before a public API release.

## 37. How is authentication implemented?

AuthService implements registration, BCrypt password verification, JWT access tokens, and refresh token rotation. Most business service SecurityFilterChain configurations still permit all requests; authorization and ownership checks remain incomplete, so the stack must not be Internet-exposed.

## 38. How would role authorization work?

A JWT resource server should validate issuer, audience, expiration, and signature, then map roles to authorities on endpoints. No such mapping exists in the current modules.

## 39. What is the refresh token plan?

AuthService issues an opaque refresh token, stores only its SHA-256 hash, rotates it during refresh, and revokes it on logout. Device-specific sessions and theft detection are not implemented.

## 40. How are secrets managed?

The .env.example contains local placeholders only. Production secrets should come from a managed secret store or Kubernetes Secret. Compose requires locally supplied placeholder replacements for the database and Grafana passwords.

## 41. What do health checks cover?

Spring Boot Actuator is declared in modules and health probes are enabled in service configuration. Broker, database, and application-level readiness still need runtime verification.

## 42. How would tracing work?

A correlation ID can pass through HTTP and Kafka headers to connect logs and traces. There is no tracing implementation in this repository yet.

## 43. How would rate limiting work?

The gateway routes service APIs and validates JWTs. A Redis-backed token bucket keyed by user and IP is still needed; no rate limit is enforced yet.

## 44. How would circuit breaking work?

PaymentService makes synchronous wallet API calls with finite timeouts. A Resilience4j circuit breaker, retry policy, and tested fallback remain to be implemented.

## 45. What is the failure recovery strategy?

PostgreSQL rollback protects local mutation atomicity. Future Kafka delivery needs an outbox relay, replay, deduplication, and dead letter handling. Restore procedures also need tested backups.

## 46. How is the frontend connected?

The React app calls authentication and business APIs through Axios and uses TanStack Query for reads. Loading, error, and empty states exist in the implemented screens. The full requested user journey and protected route design remain incomplete.

## 47. Why separate DTOs from entities?

A request record keeps HTTP input explicit and validates it without making persistence entities writable by clients. The current response still exposes entity fields; dedicated response DTOs are a future hardening step.

## 48. How would one million users change the design?

First measure peak requests, hot key distribution, data volume, and latency targets. Scale stateless API replicas, partition background work, and tune or partition PostgreSQL after profiling. User count alone is not a throughput requirement.

## 49. What are the major trade-offs?

Row locks simplify correctness but limit throughput on hot accounts or stock items. Microservice boundaries can improve team autonomy but add event, deployment, and observability complexity. The current implementation favors local correctness.

## 50. Why use Docker Compose?

It provides reproducible local PostgreSQL, Kafka, Redis, API, and frontend containers. It is intended for development, not production orchestration. Docker was unavailable in the authoring environment.

## 51. What should Kubernetes add?

Compose describes the local stack. Kubernetes Deployments, Services, probes, resource budgets, secrets, and autoscaling remain to be added and validated.

## 52. How is code coverage measured?

The root Maven pom configures JaCoCo prepare-agent and report goals. A successful verify generates a report under each module target directory. 39 Java tests and 12 frontend tests passed. One optional container test was skipped. JaCoCo measured 95.28% line and 81.82% branch coverage for local-backend.

## 53. What performance result can be claimed?

The 500-operation local run measured 141.82 operations/s. See the workload definitions in [the benchmark report](../PERFORMANCE_REPORT.md).

## 54. What should the next production milestone be?

Implement authentication and authorization, complete the cross-service workflow, add integration and concurrency tests with Testcontainers, publish outbox events, and run the full Compose environment before making production claims.



## How does the new repository boundary protect state?

WalletService handles settlement, refunds and disputes. PaymentRepository.lockFunds acquires both wallet locks in UUID order and reads spend after locking. PaymentRepository.post updates the two balances and their available amounts, then inserts both ledger entries together. A mismatch in the update counts aborts the transaction. The worker calls the service directly inside its delivery transaction.
 
 Flyway V5 adds payment_schema.disputes with a unique payment reference. The source owner can open a case for a completed or partially refunded payment. Approval locks the case and payment and refunds the remaining balance through the original reversal path. Insufficient recipient funds roll the approval back. Rejection records the reviewer and decision without moving money.

## Questions from the local run

### Why can a successful HTTP response still require a later check?

HTTP 202 means the payment and outbox request committed together. Poll the status URL for COMPLETED or FAILED, then reconcile both wallets. The load test checks the completed count after draining.

### Why check both a claim token and a deadline?

A lease can expire before a worker resumes. An old token must fail after reclaim, and the deadline makes an expired worker stop even before a replacement claims the row. A row lock keeps the business effect and successful delivery marker in one transaction.

### What did the 500-call run measure?

Each latency covers submission to the payment controller. Throughput includes outbox processing, balance checks and reconciliation. Each batch asserted unique IDs, final COMPLETED count, destination funds and a drained outbox. The browser, network and database have different bottlenecks. Quote HTTP read throughput separately.

### How would you diagnose an unexpected 403?

Check the preflight origin and requested headers before examining the application role. The browser test revealed a preflight failure. The security tests now check the named CORS source and verify that customers cannot access admin URLs.

### Why check a wallet twice before settlement?

The browser balance is a snapshot. A concurrent debit can consume funds after the confirmation dialog. The server serializes access to both wallets, checks funds under lock and writes both ledger entries in the transaction. A queued payment can therefore fail after HTTP 202.
