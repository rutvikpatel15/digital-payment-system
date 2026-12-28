# Local runtime overview

See [high-level design](HIGH_LEVEL_DESIGN.md) for system boundaries and the diagram directory.

~~~mermaid
 flowchart LR
  Browser[React and Vite] -->|Bearer JWT| MVC[Spring MVC]
  MVC -->|JDBC| DB[(PostgreSQL 18)]
  MVC --> Cache[Caffeine profile cache]
  DB -->|Outbox claim| Worker[LocalEvents]
  Worker -->|Transactional effects| DB
 ~~~
 
WalletService creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.

LocalEvents.deliver dispatches two worker tasks by default, configurable through jobs.workers (1 to 3) and jobs.batch (1 to 100). Hikari limits the process to four connections. An UPDATE selects an eligible row with FOR UPDATE SKIP LOCKED, writes a random claim token and starts a 45-second lease. The handler locks the row again and checks the claim token and lease deadline inside the transaction covering the business effect, inbox insert and SUCCESS marker. A crash before commit leaves a lease that another poll can reclaim.
 
 A runtime failure schedules exponential backoff plus zero to three seconds of jitter. Attempt six moves the row to DEAD_LETTER. Inspect the admin queue and error_message before intervening. Successful rows age out after 30 days. Repeated delivery is possible. The unique notification event key and business record state protect repeat effects. A permanently failed notification needs manual review.
 
 ## Scope and evolution
 
 One loopback JVM handles identity, profiles, transactional requests and delivery. The browser stores access credentials in memory. Profile data expires after 30 seconds or is evicted after an update commits. Spring Boot exposes health and structured ECS logs.
 
 The single primary can become a bottleneck. A future deployment could load balance stateless API replicas, centralize profile invalidation with Redis, and stream the outbox to Kafka. Send stale-tolerant reports to replicas, keep authorization and checkout on the primary, and measure hot rows before sharding. Cross-shard transfers would require a separate consistency protocol. The optional modules have different schemas and security boundaries.
 
## Local transaction boundaries

WalletService handles settlement, refunds and disputes. PaymentRepository.lockFunds acquires both wallet locks in UUID order and reads spend after locking. PaymentRepository.post updates the two balances and their available amounts, then inserts both ledger entries together. A mismatch in the update counts aborts the transaction. The worker calls the service directly inside its delivery transaction.
 
 Flyway V5 adds payment_schema.disputes with a unique payment reference. The source owner can open a case for a completed or partially refunded payment. Approval locks the case and payment and refunds the remaining balance through the original reversal path. Insufficient recipient funds roll the approval back. Rejection records the reviewer and decision without moving money.

## Running system and verification boundary

Vite listens on 5181. The React client calls Spring on 8181 using a bearer token. The development proxy also forwards /api, /actuator and /v3 to loopback. PostgreSQL port 5435 is the default. The application uses JdbcTemplate with a four-connection Hikari pool. The database-backed queue runs inside the same JVM. The gateway and separate service modules are optional deployments.

Payment used the installed PostgreSQL 18.4 service on port 5435.

Daily spend is read after both wallet locks. A beneficiary points to a wallet. Reversals need recipient funds. A pending cancellation can race with settlement, so callers must re-read the payment.
