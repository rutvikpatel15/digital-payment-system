# Distributed systems and recovery

**Implemented** means visible in the reference application. **Partial** identifies a narrower guarantee. **Optional** describes separate code paths. **Proposed** marks design work without a runtime guarantee.

| Mechanism | Status | Scope and failure mode |
|---|---|---|
| Strong consistency | Implemented for local posting | Transfer, balances and journal commit together on one PostgreSQL primary. This is not serializability across every API read |
| Eventual consistency | Implemented | Pending checkout, notifications and callbacks converge through workers. Dead letters need intervention |
| Idempotency | Partial | Same payment key and movement replay. Refund keys are payment-scoped. Arbitrary writes have no universal deduplication contract |
| Transactional outbox | Implemented | Payment submission inserts internal work. V6 triggers materialize external events atomically with business writes |
| At-least-once processing | Partial | A claim may expire and be retried. Finite retry budgets cannot guarantee successful delivery. A receiver can see a duplicate after a lost acknowledgement |
| Duplicate handling | Implemented locally | Notification event key, terminal payment guards, unique subscription/event pair. External consumers must persist processed event IDs |
| Leases and competing consumers | Implemented | Eligible rows are claimed with SKIP LOCKED and a random token. Expiry makes abandoned work eligible. Ordering is not global |
| Retry, backoff and dead letters | Implemented | Internal and webhook retries differ. Use the [recovery guide](WEBHOOK_RECOVERY.md) for manual redelivery |
| Gateway | Optional | Configured Spring Cloud routes and JWT filtering. A direct service request can bypass the gateway |
| Kafka | Optional | Distributed wallet OutboxPublisher and notification WalletEventConsumer. Local work uses PostgreSQL |
| Distributed transactions | Partial | The distributed payment service calls a separate wallet. A remote commit and local failure cannot be undone by local rollback |
| Saga | Proposed | Persist step IDs, resume uncertain operations by lookup and issue idempotent compensations. A refund alone is not a saga coordinator |
| Circuit breaker | Proposed | Bound downstream calls, open on sustained failure and probe recovery. Never convert a timeout to a successful payment |
| Rate limiting | Proposed | Budget by authenticated caller and endpoint. Allow status checks during checkout throttling |
| Service discovery | Proposed | Current gateway routes use configured URLs. Registry or platform discovery would require readiness and failover handling |
| Distributed caching | Proposed | Caffeine profiles are process-local. Redis could share short-lived metadata, with invalidation and failure policy |
| Partitioning | Proposed | Time-based journal partitions require retention and global operation lookup design |
| Horizontal scaling | Partial | Database claims support contention between workers. Multi-host failover and capacity are unverified |

## Internal worker lifecycle

~~~mermaid
stateDiagram-v2
  [*] --> PENDING
  PENDING --> PROCESSING: claim
  RETRY --> PROCESSING: due
  PROCESSING --> PROCESSING: expired lease reclaimed
  PROCESSING --> SUCCESS: effects and acknowledgement commit
  PROCESSING --> RETRY: runtime failure below limit
  PROCESSING --> DEAD_LETTER: sixth failure
  SUCCESS --> [*]: prune after 30 days
~~~

LocalEvents checks a live claim in the handling transaction. A policy decline can therefore produce a FAILED payment and a SUCCESS job. On exhaustion for payment.request, the guarded failure update can mark a still-pending payment FAILED. Do not interpret a replayed job as authorization to reopen a terminal payment.

## Failure recovery

~~~mermaid
flowchart TD
  Error[Response missing] --> Kind{Boundary}
  Kind -->|client| Lookup[Lookup payment or replay same keyed intent]
  Kind -->|internal worker| Lease[Inspect claim and wait for expiry]
  Kind -->|subscriber| Verify[Inspect attempt and receiver deduplication]
  Lookup --> Reconcile[Compare payment, transfer and ledger]
  Lease --> Reconcile
  Verify --> Retry[Retry delivery only]
  Reconcile --> Match{Consistent}
  Match -->|yes| Observe[Return stored state]
  Match -->|no| Hold[Quarantine and investigate]
~~~

A subscriber might commit and then lose its response. Atomically store event ID and local business effect before acknowledging. Treat late events as historical facts. Query current state when arrival order matters. See [the callback diagram](PAYMENT_FLOWS.md#signed-delivery-and-recovery).
