# Local implementation

See the [low-level design](LOW_LEVEL_DESIGN.md) for class contracts. This page retains the launcher and request walkthroughs.
 
 ~~~mermaid
 classDiagram
  WalletController --> WalletService
  WalletService --> PaymentProcessing
  PaymentProcessing --> MoneyPolicy
  PaymentProcessing --> PaymentRepository
  WalletService --> PaymentRepository
  PaymentRepository --> JdbcTemplate
  AuthController --> AuthService
  AuthService --> JdbcTemplate
  LocalEvents --> TransactionTemplate
  LocalEvents --> JdbcTemplate
  ProfileController --> ProfileService
  ProfileService --> Caffeine
 ~~~
 
 WalletService creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.
 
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
 
 The controller accepts records with Jakarta validation. ApiErrors maps validation and state conflicts. Local code uses parameterized JdbcTemplate statements even with Hibernate validation configured. Services own transactions. Some SQL remains in services. LocalDocument serializes a single-page ASCII PDF. Two wallet locks use constant space. Computing daily spend scans matching index entries.
 
## Local transaction boundaries

WalletService handles settlement, refunds and disputes. PaymentRepository.lockFunds acquires both wallet locks in UUID order and reads spend after locking. PaymentRepository.post updates the two balances and their available amounts, then inserts both ledger entries together. A mismatch in the update counts aborts the transaction. The worker calls the service directly inside its delivery transaction.
 
 Flyway V5 adds payment_schema.disputes with a unique payment reference. The source owner can open a case for a completed or partially refunded payment. Approval locks the case and payment and refunds the remaining balance through the original reversal path. Insufficient recipient funds roll the approval back. Rejection records the reviewer and decision without moving money.

## Launcher and worker lifecycle

~~~mermaid
sequenceDiagram
    participant CMD
    participant PS as Windows PowerShell
    participant JVM as LocalApplication
    participant V as Vite
    CMD->>PS: start-local
    PS->>PS: Lock runtime and verify ports and credentials
    PS->>JVM: Execute local-backend JAR
    PS->>JVM: Poll health and confirm listener PID
    PS->>V: Launch node with strict port
    PS->>V: GET root and proxied health
    PS->>JVM: CORS preflight and OpenAPI probes
    CMD->>PS: stop-local
    PS->>PS: Check PID, creation time, executable and arguments
    PS->>V: Write PID-specific stop file
    PS->>JVM: Request context close
~~~

Daily spend is read after both wallet locks. A beneficiary points to a wallet. Reversals need recipient funds. A pending cancellation can race with settlement, so callers must re-read the payment.
