# Webhook delivery and recovery

## State transitions

```mermaid
flowchart TD
  P[PENDING] --> C[PROCESSING with lease]
  C -->|2xx| S[DELIVERED]
  C -->|Timeout, network, 408, 429 or 5xx| B{Attempts left?}
  B -->|Yes| R[RETRY at due time]
  B -->|No| D[DEAD_LETTER]
  R --> C
  C -->|Permanent response or blocked URL| D
  C -->|Lease expired| L[Record LEASE_EXPIRED]
  L -->|Attempts left| C
  L -->|Exhausted| D
  D -->|Authenticated manual retry| R
```

A short PostgreSQL transaction claims a due delivery using FOR UPDATE SKIP LOCKED. It assigns a random fencing token and journals the attempt. The virtual thread performs the HTTP request after commit. A second transaction accepts a result only while the matching token and lease are valid. If the process exits between sending and recording the result, another worker can deliver the same event. The receiver must deduplicate by event ID.

## Operating parameters

Use Spring properties on the backend. The isolated runner overrides polling and the attempt budget for its demonstration.

| Property | Default | Meaning |
|---|---:|---|
| webhooks.workers | 2 | Concurrent worker limit per JVM, clamped to 1–8 |
| webhooks.batch | 8 | Maximum claims per worker per poll, clamped to 1–100 |
| webhooks.attempts | 6 | Attempts including the first, clamped to 1–12 per cycle |
| webhooks.connect-ms | 2000 | Connection timeout, 100–10000 ms |
| webhooks.timeout-ms | 5000 | Response header deadline, 100–30000 ms |
| webhooks.poll | 1000 | Fixed delay between scheduling passes in milliseconds |
| webhooks.initial | 3000 | Initial scheduling delay in milliseconds |

Lease duration is 15 seconds plus the whole seconds of the request timeout. Shutdown stops new claims and waits for active calls before interrupting overdue workers. If the database is unavailable during completion, lease recovery is the fallback. The worker discards response bodies and stores only outcome, optional HTTP status and timing.

Retries begin at one second, doubling to a five-minute base with up to 50 percent jitter. A valid Retry-After delta or RFC 1123 date can increase the delay up to 24 hours. The worker never follows redirects. Most 4xx responses require correction and go directly to dead letter.

## Recover a delivery

1. Fetch GET /api/v1/webhooks/{id}/deliveries?failed=true with the owning account. Pending retries appear in the unfiltered list.
2. Inspect GET /api/v1/webhooks/{id}/deliveries/{delivery}/attempts. A missing HTTP status indicates that a valid response was not recorded. Check reachability, timeout, signing configuration, lease expiry and receiver clock.
3. Correct the receiver or its configuration. Verify allowlisting again if the URL changed. Replacement rotates the secret and outstanding deliveries follow the new URL.
4. Ensure the subscription is enabled. POST /api/v1/webhooks/{id}/deliveries/{delivery}/retry without a body. A 202 schedules a fresh bounded cycle. A 409 means this delivery is ineligible. Manual retry preserves attempt history and event ID.
5. Confirm DELIVERED and a matching receiver inbox record. Never repeat a payment or refund to repair a notification.

## Observability

Micrometer registers webhook.events.created as the retained event count, webhook.queue by status for PENDING, RETRY, PROCESSING and DEAD_LETTER, webhook.workers.active, webhook.attempts by success or failure, webhook.retries for automatic retries and webhook.delivery.latency for finished sends. Queue and event gauges read the database at scrape time. Attempt counters and timers are process local. Lease loss is visible in the attempt history. Structured logs identify delivery UUID, attempt number, resulting state, outcome and HTTP status. Worker exceptions log only their class.

No public metrics endpoint was added. Use an authorized registry or secured monitoring environment. Watch for increasing pending and dead-letter counts, high latency, repeated timeouts or expired leases. Events and attempts have no automatic retention job in V6. Review volume and retention requirements before sustained use.
