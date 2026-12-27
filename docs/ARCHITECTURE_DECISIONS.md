# Architecture decisions

These decisions apply to the local application and Java SDK as of Phase 5.

## 1. Keep the facade as the financial transaction boundary

The public WalletService methods are already called through Spring proxies by controllers and LocalEvents. Keep the existing transaction annotations, default propagation and lock sequence. Construct the internal PaymentProcessing collaborator with the injected PaymentRepository. This permits the same proxy and test spy to participate in every posting. Calling the collaborator directly outside that facade is unsupported. A separate transactional proxy for each step risks marking a caught pre-posting decline rollback-only.

## 2. Guard writes as well as reads

A payment lock serializes settlement, cancellation and refunds. Completion and failure updates now also require PENDING. The status update after a reversal requires a captured or partially refunded payment. An affected-row count other than one aborts the command. A previously processed refund key must be checked before state eligibility so a client can recover the original result even after full reversal.

Preserve signed double-entry amounts, BigDecimal numeric comparison and the database's V6 trigger semantics. Do not change an existing migration. No additional schema object was needed.

## 3. Keep the HTTP wire contract

ApiErrors.Failure serializes the existing error and time strings. Missing headers, required query parameters, malformed JSON and type conversion errors have a common 400 validation message. Framework security failures still pass through Spring Security. Generated schemas describe the existing wallet, payment and reconciliation projections including snake_case database columns and optional statusUrl. Dynamic maps remain in several Java signatures to preserve callers. Schema checks in the live SDK suite guard against drift.

## 4. Separate request tracing from durable event identity

CorrelationFilter validates or generates a UUID in X-Correlation-ID before authentication. It sets requestId in SLF4J MDC for the request and restores the previous value in a finally block. PaymentClient generates the ID once before its retry loop and exposes it through PaymentException.Api.requestId(). The identifier is diagnostic and cannot authorize an operation or deduplicate a payment.

PaymentRepository can log the operation UUID and topic at DEBUG while request MDC is active. An insertion log is not proof of commit. Internal worker errors identify the job and attempt. V6 already uses a payment or transfer UUID for business correlation. WebhookOutbox loads it together with the event ID. WebhookSender sends the business UUID in X-Correlation-ID and the worker logs it with delivery and attempt metadata. The signed JSON remains authoritative. The HTTP header alone is untrusted. Worker threads do not inherit caller tokens or request MDC.

## 5. Preserve queue isolation

Webhook delivery still uses independent claim and finish transactions. WebhookSender revalidates the destination, signs the original body and closes each response stream. WebhookRetryPolicy classifies typed outcomes. The worker restores interruption after the database update. Poll submission and shutdown share a monitor so the executor cannot close between the shutdown check and task submission. No network operation takes this monitor.

Webhook IDs survive retries. Delivery is unordered and at least once within the recovery policy. Receivers need durable deduplication. Retention is not automated. See [security](WEBHOOK_SECURITY.md) and [recovery](WEBHOOK_RECOVERY.md).

## 6. Retain the existing index set

The isolated runner saves PostgreSQL plans for owner and wallet projections, transfer history and outgoing payments. Small synthetic fixtures establish SQL validity and show the planner's choices. They cannot predict production throughput. The next index decision needs a representative distribution, write cost and repeat measurements.
