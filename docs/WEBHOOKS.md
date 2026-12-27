# Webhooks for simulated payments

The local Spring Boot application sends a signed JSON POST for each matching event. A subscription belongs to one authenticated account and covers its **outgoing** payments and direct transfers. Internal transfers used to settle and reverse payments do not generate additional transfer callbacks.

## Run the local demonstration

From the repository root, with JDK 21 in JAVA_HOME, Maven and the existing PostgreSQL 18 binaries, use Windows PowerShell 5.1.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
```

The script checks a disposable cluster, verifies V6 and the backend, then runs a test-profile JVM and the [loopback receiver](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/LocalWebhookReceiver.java) on temporary ports. [LivePaymentTest](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/LivePaymentTest.java) creates synthetic accounts and subscribes using the SDK. Watch for Accepted lines. The receiver processes the first event but responds 503. A retry succeeds without applying the effect twice. An old signing key then causes a 401. The test installs the rotated secret and requests redelivery. It exercises capture, a partial refund, the remaining refund and an insufficient-funds payment. No external receiver is needed.

## Architecture

```mermaid
flowchart LR
  A[Authenticated payment command] --> B[Local WalletService]
  Q[Internal payment worker] --> B
  Q -->|Exhausted pending payment| P[(Payment tables)]
  B --> P
  P -->|V6 row triggers| E[(Webhook events)]
  S[(Enabled subscriptions)] --> D[(Webhook deliveries)]
  E --> D
  D -->|Claim and commit| W[Webhook workers]
  W -->|Signed POST| R[Receiver inbox]
  W -->|Fenced completion| D
  W --> H[(Attempt history)]
```

```mermaid
sequenceDiagram
  participant C as Caller
  participant B as Local backend
  participant P as PostgreSQL
  participant W as Delivery worker
  participant R as Receiver
  C->>B: Submit keyed payment
  B->>P: Insert PENDING payment in transaction
  P->>P: Insert event and enabled owner deliveries
  B->>P: Insert internal settlement job
  alt success
    B->>P: Commit
    B-->>C: 202 with payment ID
    W->>P: Lock eligible row and commit lease and attempt
    W->>R: Signed raw JSON
    R-->>W: HTTP status
    W->>P: Finish attempt if claim still valid
  else unexpected error
    B->>P: Roll back payment, jobs and event
  end
```

Capture and reversal use their own database transactions. Triggers also see the internal queue's terminal failure update. Event creation depends on PostgreSQL, so an outbox write failure rolls back its originating transaction. A downstream HTTP failure cannot change the committed payment. The HTTP worker uses a separate pool and never holds a transaction across the network call.

## Version 1 payload

Illustrative synthetic event. JSON property order and whitespace are not contractual. Verify the received bytes.

```json
{
  "id": "49376503-79a6-456c-8b94-ca74d7f0542e",
  "type": "payment.partially_refunded",
  "version": 1,
  "createdAt": "2026-12-27T12:00:00+00:00",
  "resourceId": "25de8704-f667-4a28-8dbc-ea1d4dec7dc1",
  "correlationId": "25de8704-f667-4a28-8dbc-ea1d4dec7dc1",
  "data": {
    "amount": 10.00,
    "refundedAmount": 2.50,
    "refundId": "4c4d77f5-7362-4810-829b-04459b84994c",
    "status": "PARTIALLY_REFUNDED"
  }
}
```

Amounts are decimal simulated INR. Payment and refund events share the payment UUID as correlation ID. A direct transfer correlates to itself. Each committed refund produces two events with different event IDs.

| Type | Resource | Data |
|---|---|---|
| payment.created | Payment | amount, PENDING status |
| payment.completed | Payment | amount, COMPLETED status |
| payment.failed | Payment | amount, FAILED status |
| payment.cancelled | Payment | amount, CANCELLED status |
| payment.partially_refunded | Payment | amount, cumulative refundedAmount, refundId, PARTIALLY_REFUNDED status |
| payment.refunded | Payment | amount, cumulative refundedAmount, refundId, REFUNDED status |
| refund.completed | Refund | amount of this reversal, paymentId, COMPLETED status |
| wallet.transfer.completed | Direct transfer | amount |

Delivery is at least once within the retry and manual recovery policy. Order is not guaranteed. Use event ID for duplicate detection and the payment API for current state.

## REST contract

Use a bearer access token. Paths below follow `/api/v1/webhooks`. See [Swagger UI](http://localhost:8181/swagger-ui/index.html) or [OpenAPI JSON](http://localhost:8181/v3/api-docs) on the normal local application. The isolated runner uses a temporary port.

| Method | Suffix | Result |
|---|---|---|
| POST | root | 201, subscription and one-time secret |
| GET | root | Owner subscriptions without secrets |
| PUT | /{id} | Replace destination and return new secret |
| PUT | /{id}/state | Set enabled flag |
| POST | /{id}/rotate | Return new secret |
| DELETE | /{id} | 204, remove subscription and its delivery history |
| GET | /{id}/deliveries | Delivery status and attempts count, use failed=true for dead letters |
| GET | /{id}/deliveries/{delivery}/attempts | Newest first, includes HTTP status when available |
| POST | /{id}/deliveries/{delivery}/retry | 202, enqueue enabled dead letter |

Registration and replacement take a JSON object with a destination string. State changes take `{"enabled":false}` or `{"enabled":true}`. Lists use zero-based page and size 1–100, default 20. Expect 400 for invalid inputs, 401 without authentication, 404 for unknown or other owners' subscriptions and 409 for duplicates or ineligible retries. Disabling pauses existing work and prevents new fan-out. In-flight calls may finish. Replacing the URL routes outstanding work to the new allowlisted destination.

See [security](WEBHOOK_SECURITY.md), [recovery](WEBHOOK_RECOVERY.md) and [Java SDK examples](../payment-sdk-java/README.md).
