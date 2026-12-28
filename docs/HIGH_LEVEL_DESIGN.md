# High-level design

**Scope** · The reference system simulates INR payments between registered accounts. A successful submission means durable intent. A successful settlement means funds moved. A successful notification means a downstream observer received information. These acknowledgements have different failure modes.

## Context

~~~mermaid
flowchart LR
  Customer -->|browser| Platform[Digital Payment System]
  Admin -->|review and reconcile| Platform
  Consumer[Java application] -->|HTTP via SDK| Platform
  Platform -->|optional signed callback| Receiver[Subscriber]
~~~

No bank, card processor or external identity provider participates. Trust boundaries occur at the HTTP API, database connection and outbound destination. Use synthetic data only.

## Containers and ownership

~~~mermaid
flowchart TB
  Browser --> Vite[React and Vite]
  Vite -->|API proxy| JVM[Spring Boot local backend]
  Consumer[Standalone SDK] --> JVM
  JVM -->|JDBC| PG[(PostgreSQL 18)]
  JVM -->|optional HTTPS| Subscriber
~~~

The diagram shows runtime processes, not a Docker requirement. Windows defaults are UI 5181, backend 8181 and PostgreSQL 5435. The [demo](DEMO_GUIDE.md) allocates loopback ports instead.

| Requirement | Authority | Observable completion |
|---|---|---|
| Register, authenticate, rotate and revoke sessions | AuthController, AuthService and Spring Security | Access JWT plus database-backed refresh session. Role and resource checks still apply |
| Maintain profile and beneficiaries | ProfileService and WalletService | Account-scoped profile or saved recipient. Profile cache expires after 30 seconds and holds up to 512 keys per process |
| Fund and transfer | WalletService and PaymentRepository | A committed balance change with journal evidence. No cached balance authorizes a debit |
| Accept, cancel and settle | PaymentProcessing and LocalEvents | HTTP 202 returns a payment ID. Observe the state before treating it as paid |
| Reverse or dispute | WalletService with payment and dispute locks | Reverse transfer, refund row and updated cumulative state. Original transfer remains visible |
| Explain balances | Ledger entries, statements and reconciliation | Compare signed totals with stored balances. Expose discrepancies for investigation |
| Notify | Internal outbox and notification inbox | A separate delivery transaction records the internal effect |
| Integrate externally | WebhookSubscriptions, webhook triggers and WebhookWorker | A recorded attempt and eventual delivery or dead letter, independent of the payment commit |

## Quality attributes and failure boundaries

- **Integrity before availability.** Without the authoritative database the server cannot safely post money. A timeout after commit is ambiguous. Preserve the original key, retry the same intent and inspect its ID.
- **Responsiveness.** The request does not wait for settlement or receiver availability. Queue age, completion latency and acceptance latency therefore need separate measurements. No availability or latency SLO has been established.
- **Durability and recovery.** A crash before commit rolls back the entire posting. After commit the durable job can outlive the JVM. Expiring claims allow recovery. Repeated downstream effects require deduplication.
- **Operability.** Use Actuator health, correlation IDs, internal job IDs, payment IDs, webhook attempt histories and queue counts together. Never log tokens. Inspect the oldest eligible work as well as counts. Health alone cannot establish financial correctness.
- **Resource bounds.** JDBC pool capacity and hot rows limit throughput even with virtual threads. The [measurements](BENCHMARK_RESULTS.md) use one host. [Capacity estimates](CAPACITY_ESTIMATION.md) are hypothetical.

## Deployment alternatives

The [local components](PAYMENT_FLOWS.md#local-backend) share one Spring transaction manager and one PostgreSQL database with schemas for authentication, profiles, wallet state, transactions, payments and notifications. Flyway migrations own this model. A single database permits atomic posting but couples write availability to one primary.

The [separate modules](PAYMENT_FLOWS.md#distributed-modules) use an API Gateway with configured destinations for authentication, users, wallets, payments, ledger and notifications. The payment service calls the wallet service over HTTP. Wallet events can reach the notification consumer through Kafka. The local launcher bypasses the gateway and broker. Do not expose direct service ports as if they enforced the local security contract.

For prospective replication, worker scaling and disaster recovery, see [scaling trade-offs](SCALABILITY.md). For code and design decisions see the [low-level design](LOW_LEVEL_DESIGN.md), [decision records](adr/README.md) and [distributed capability matrix](DISTRIBUTED_SYSTEMS.md).

## Diagram directory

[Class model and SDK](LOW_LEVEL_DESIGN.md) · [payment, state, accounting, authentication, outbox and webhook sequences](PAYMENT_FLOWS.md) · [refund, transfer, concurrent settlement and rollback](CONCURRENCY.md) · [ER model and reconciliation](DATABASE_DESIGN.md) · [worker lifecycle and recovery](DISTRIBUTED_SYSTEMS.md)
