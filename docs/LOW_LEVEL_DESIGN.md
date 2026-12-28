# Low-level design

Use [the high-level design](HIGH_LEVEL_DESIGN.md) for deployment boundaries. This guide follows the local implementation. Identically named distributed services have separate types and persistence rules.

## Posting dependencies

~~~mermaid
classDiagram
  WalletController --> WalletService
  WalletService *-- PaymentProcessing
  PaymentProcessing --> PaymentRepository
  PaymentRepository --> JdbcTemplate
  PaymentRepository ..> Funds
  PaymentProcessing ..> Movement
  PaymentProcessing ..> PaymentState
  PaymentProcessing ..> MoneyPolicy
  class WalletService {
    +payment()
    +settle()
    +refund()
    +reconcile()
  }
  class PaymentProcessing {
    lockIntent()
    submit()
    transfer()
    settle()
    refund()
  }
  class PaymentRepository {
    lockKey()
    lockFunds()
    post()
    recordRefund()
  }
~~~

### From HTTP to commit

1. [WalletController](../backend/local-backend/src/main/java/com/rutvik/payment/local/WalletController.java) binds the HTTP input. [WalletService](../backend/local-backend/src/main/java/com/rutvik/payment/local/WalletService.java) resolves the JWT identity, checks ownership or applicable admin access and establishes Spring transaction boundaries. Wallet creation checks the requested owner. A missing wallet returns 404 and an unauthorized owner returns 403. The facade also exposes entries, saved beneficiaries, export, document and dispute operations.
2. The facade constructs [PaymentProcessing](../backend/local-backend/src/main/java/com/rutvik/payment/local/PaymentProcessing.java) using the injected repository. This package-private collaborator has no independent transaction proxy. Calling it outside the facade would lose the multi-statement boundary. Payment submission validates the amount, key and distinct endpoints through lockIntent before submit checks paymentForKey. Keys must be nonblank and at most 255 characters. An existing intent returns its original ID and status URL.
3. [Movement](../backend/local-backend/src/main/java/com/rutvik/payment/local/domain/Movement.java) models source, destination and amount. requireDistinctWallets excludes self transfers. requireSameIntent checks a replay against the stored movement. [MoneyPolicy](../backend/local-backend/src/main/java/com/rutvik/payment/local/MoneyPolicy.java) accepts positive BigDecimal values with scale at most two and at most 17 integer digits. Even 1.000 fails the scale check. authorize compares the amount with available funds and spent plus amount with the daily limit.
4. [PaymentRepository](../backend/local-backend/src/main/java/com/rutvik/payment/local/PaymentRepository.java) owns JDBC statements. lockKey serializes same-key decisions. lockFunds returns a Funds record containing balance, dailyLimit and spent. post writes the transfer and coordinates journal and balance changes. enqueue persists work in the current transaction. Public results frequently use row maps, so column aliases and type conversions are part of the internal contract.
5. settle locks the payment. A non-PENDING row ends processing without another transfer. A fresh posting uses a key derived from the payment ID. Only MoneyPolicy.Declined is translated into a failed payment. Other runtime exceptions propagate so partial writes roll back.
6. [PaymentState](../backend/local-backend/src/main/java/com/rutvik/payment/local/domain/PaymentState.java) defines the six [states](PAYMENT_FLOWS.md#payment-states). refundable accepts COMPLETED and PARTIALLY_REFUNDED. afterRefund checks positive cumulative reversal no greater than capture. recordRefund persists the reversal reference and next state. See [refund ordering](CONCURRENCY.md).

[ApiErrors](../backend/local-backend/src/main/java/com/rutvik/payment/local/ApiErrors.java) maps missing records to 404, duplicate keys and illegal state to 409, and invalid arguments or binding failures to 400. Its Failure record carries error and time. Spring Security and explicit HTTP status exceptions have their own paths. Do not treat every failure as retryable.

## Webhook delivery

| Type | Contract and design consequence |
|---|---|
| [WebhookController](../backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookController.java) | HTTP adapter for /api/v1/webhooks. Endpoint requires a nonblank destination up to 1,024 characters. State requires enabled. Subscription, Issued, Delivery and Attempt separate provisioning from history. Keep the issued secret private. |
| [WebhookSubscriptions](../backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookSubscriptions.java) | register, list, replace, rotate, state and delete scope operations to an owner. Replacement and rotation change key version. deliveries and attempts expose history. retry requests another cycle. Deletion cascades through delivery history. |
| [WebhookOutbox](../backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookOutbox.java) | V6 database triggers create events. claim and finish run in separate transactions. Job carries delivery ID, claim, subscription, key version, destination and payload. Its string representation omits payload details. A stale claim cannot acknowledge newer work. |
| [WebhookWorker](../backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookWorker.java) | poll dispatches bounded work on virtual threads. one claims before I/O. record persists the outcome. Default poll 1,000 ms, six attempts per cycle, lease 15 seconds plus whole timeout seconds. Restore interruption after JDBC bookkeeping. |
| [WebhookSender](../backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookSender.java) | AutoCloseable transport using a reusable JDK HTTP client. Signs timestamp and body, disallows redirects and reads Retry-After. No row lock spans the receiver call. |
| [WebhookRetryPolicy](../backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookRetryPolicy.java) | Result.decide maps Outcome to DELIVERED, RETRY or DEAD_LETTER. A 2xx succeeds. HTTP 408, 429, server failures, timeouts, network errors and interruptions can retry within budget. backoff caps the exponential base at 300 seconds before jitter and considers retry hints. |

## SDK integration

~~~mermaid
sequenceDiagram
  participant App as Consumer
  participant SDK as PaymentClient
  participant API as Local API
  participant Hook as WebhookVerifier
  App->>SDK: login with Credentials
  SDK->>API: POST /api/v1/auth/login
  SDK-->>App: Tokens
  App->>SDK: Build authenticated client and createPayment
  SDK->>API: POST /api/v1/payments with stable key
  SDK-->>App: Payment ID
  App->>SDK: payment by ID until terminal or deadline
  API-->>App: Optional signed POST to subscribed receiver
  App->>Hook: verify original bytes and headers
  Hook-->>App: Event for durable deduplication
~~~

[PaymentClient](../payment-sdk-java/src/main/java/com/rutvik/payment/sdk/PaymentClient.java) implements AutoCloseable. Builder configures origin, token, HTTP deadlines and zero to four additional attempts. Retry eligibility covers reads and keyed submission. Do not generalize this to arbitrary writes. Reuse the configured client until all calls finish. Keep token refresh and replacement under caller control. Credentials, Refresh and Tokens model authentication. SDK Movement uses sourceWallet and destinationWallet. Wallet, Transfer, Payment, Refund and Transaction model results. [PaymentException](../payment-sdk-java/src/main/java/com/rutvik/payment/sdk/PaymentException.java) distinguishes API rejection from transport uncertainty.

[WebhookVerifier](../payment-sdk-java/src/main/java/com/rutvik/payment/sdk/WebhookVerifier.java) verifies the v1 HMAC-SHA256 over the timestamp, a period and original bytes using constant-time comparison. It checks a five-minute clock window in either direction before returning Event with Data. Verification does not store replay state. Record the event ID atomically with the consumer effect.

## Design review

The facade centralizes authorization and transaction scope. Value records carry intent, policy functions isolate decisions, and the repository owns SQL. The SDK builder avoids constructor overloads. AutoCloseable supplies a lifecycle contract. Concrete dependencies such as PaymentRepository mean dependency inversion is partial. Adding a payment state requires coordinated SQL, policy, API and test review. See [SOLID analysis](SOLID_PRINCIPLES.md), [patterns](DESIGN_PATTERNS.md) and the [Spring consumer](SPRING_BOOT_INTEGRATION.md).
