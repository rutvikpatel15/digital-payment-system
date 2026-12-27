# Design patterns in the local payment platform

| Pattern | Where it is used | Decision and alternative |
|---|---|---|
| Facade | WalletService and SDK PaymentClient | Stable entry points protect controller and consumer contracts. Exposing posting collaborators directly would let callers bypass authorization or transaction boundaries. |
| Repository | PaymentRepository and WebhookOutbox | Payment SQL and delivery claims need explicit PostgreSQL locking semantics. A generic CRUD repository would hide ordering and claim predicates. The optional distributed services continue to use JPA repositories. |
| Policy | MoneyPolicy, PaymentState, Movement.requireSameIntent and WebhookRetryPolicy | Pure decisions are exercised without a database or HTTP server. Inline conditionals had duplicated identity and refund checks. |
| Adapter | WebhookSender and REST controllers | The sender isolates JDK HTTP mechanics and turns network outcomes into retry policy inputs. Controllers translate HTTP and authenticated subjects into application calls. A new external transport library was unnecessary. |
| Builder | PaymentClient.builder and JDK HttpRequest builders | A configured immutable client can be shared across threads. Multiple positional timeout and retry constructors would make calls harder to review. |
| Transactional outbox | LocalEvents and the V6 webhook tables | Separate durable queues isolate settlement jobs from delivery attempts. Sending HTTP inside settlement would hold locks during receiver I/O. |
| Competing consumers | LocalEvents and WebhookWorker | PostgreSQL SKIP LOCKED coordinates claims. Expiring leases and fencing tokens allow recovery. No broker is required in local mode. |
| Cache-aside | ProfileService | Existing profile reads populate the cache and writes invalidate after commit. This behavior stays separate from the wallet balance path. |

## Alternatives considered

* **Strategy** would help if different receiver classes required independently selectable retry algorithms. There is one policy today. An enum switch makes new outcomes visible to the compiler.
* **Factory** would be useful for multiple provider-specific clients. PaymentClient already has a builder. The webhook worker owns a single sender with a shared JDK HTTP client.
* **State objects** would be useful if each payment state had a substantial, independent workflow. The local lifecycle currently uses an enum, policy checks, row locks and conditional SQL. Unknown stored states are never silently mapped to PENDING.
* **A separate service per command** would create more transaction handoffs without improving fund safety. PaymentProcessing shares a single posting algorithm for direct transfers, captures and reversals.

See [architecture decisions](ARCHITECTURE_DECISIONS.md) and [SOLID examples](SOLID_PRINCIPLES.md).
