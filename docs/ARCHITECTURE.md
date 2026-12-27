# Local payment architecture

The normal development path is a Java 21 Spring Boot application on 8181, PostgreSQL 18 on 5435 and React on 5181. The standalone Java SDK and UI call the same local v1 API. Simulated funds only. The optional gateway and distributed modules are separate deployment paths with different contracts. See [the repository overview](../ARCHITECTURE.md) for broader context.

## Boundary changes in Phase 5

| Before | Current implementation |
|---|---|
| WalletService performed replay matching, settlement, reversal and SQL writes inline | WalletService owns authorization and transactions. PaymentProcessing coordinates the posting path through PaymentRepository. |
| Payment and transfer branches each compared the same three request fields | Movement checks both wallet IDs and numeric equality. |
| Refund and dispute eligibility repeated status lists | PaymentState defines eligibility and cumulative refund outcomes. |
| WebhookController executed SQL and mapped rows | WebhookSubscriptions accepts an owner UUID and executes owner-scoped operations. The controller handles HTTP and JWT extraction. |
| WebhookWorker combined leasing, network I/O, response classification and retry timing | WebhookWorker coordinates WebhookOutbox, WebhookSender and WebhookRetryPolicy. |
| API handlers created separate error maps | ApiErrors constructs a typed Failure record with the original error and time fields. |

```mermaid
flowchart TD
  UI[React] --> HTTP[Local v1 HTTP]
  SDK[Java SDK] --> HTTP
  HTTP --> Filter[CorrelationFilter and Spring Security]
  Filter --> WC[WalletController]
  WC --> WS[WalletService]
  WS --> PP[PaymentProcessing]
  PP --> D[Movement, PaymentState and MoneyPolicy]
  PP --> Repo[PaymentRepository]
  WS --> Repo
  Repo --> PG[(PostgreSQL)]
  WS -->|Wallet and reporting SQL| PG
  PG -->|Internal jobs| LE[LocalEvents]
  LE --> WS
  Filter --> HC[WebhookController]
  HC --> HS[WebhookSubscriptions]
  HS --> PG
  PG -->|V6 row triggers| Out[(Webhook events and deliveries)]
  Worker[WebhookWorker] --> Store[WebhookOutbox]
  Store --> Out
  Worker --> Retry[WebhookRetryPolicy]
  Worker --> Send[WebhookSender]
  Send --> Sec[WebhookSecurity]
  Send --> Receiver[Allowlisted receiver]
```

## Packages and dependencies

* `com.rutvik.payment.local` contains the local HTTP adapters, application services, JDBC repository, authentication and internal job handling. PaymentProcessing is an internal collaborator constructed with the same repository instance as the facade. It needs neither a Spring proxy nor a second transaction.
* `local.domain` contains immutable movement data and the local payment state policy. Only JDK dependencies are permitted. MoneyPolicy remains a pure, package-private helper in the root package.
* `local.webhook` owns subscription management, signing, scheduling, attempt persistence and HTTP delivery. WebhookSubscriptions still shares the public nested response and request records with the controller. These records are part of the existing source contract.
* `com.rutvik.payment.sdk` belongs to the standalone Maven module. It uses Jackson and JDK HTTP APIs. It has no application context, server class or shared database dependency.

## Transaction boundaries

```mermaid
sequenceDiagram
  participant W as WalletService
  participant P as PaymentProcessing
  participant R as PaymentRepository
  participant DB as PostgreSQL
  W->>R: Lock payment for refund
  W->>W: Check caller owns source or is admin
  W->>P: Refund within current transaction
  P->>R: Look up payment and request key
  alt Prior refund
    P-->>W: Return original or reject changed amount
  else New refund
    P->>P: Check eligibility and remaining value
    P->>R: Acquire reversal key and ordered wallet locks
    R->>DB: Read balance and spend after locks
    P->>R: Post transfer, paired entries and internal event
    P->>R: Insert refund and guard status update
    R->>DB: V6 creates refund and payment events
    P-->>W: Return refund row
  end
  W->>DB: Commit together or roll back on unexpected failure
```

Submission takes the advisory key lock before checking for an existing intent. Settlement locks the payment first. A non-pending row returns the historical notification topic unchanged. An expected pre-write MoneyPolicy.Declined changes a pending payment to FAILED. Other exceptions leave the transaction for rollback. A dispute approval calls the same refund path inside its outer transaction. No nested commit is required.

Transfers acquire both wallet locks in sorted UUID order and then read spend at READ COMMITTED. Refunds reuse that posting path in the reverse direction. Deposits and transfers share projection checks and paired journal writes. Reconciliation compares posted balance, available projection and ledger total.

Webhook claim and completion run in separate short transactions. The signed HTTP call happens between them. Only a current, unexpired claim may record a result. See [webhook architecture](WEBHOOKS.md), [recovery](WEBHOOK_RECOVERY.md), [decisions](ARCHITECTURE_DECISIONS.md) and [quality checks](CODE_QUALITY.md).
