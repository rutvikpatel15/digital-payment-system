# Scalability boundaries

These results describe a two-account loopback workload on one laptop. Concurrency is a count of simultaneous virtual clients sharing two signed accounts. Authentication, HTTP, PostgreSQL, background processing and the receiver compete on the same host. Hardware, warm-up, batch size and polling affect comparisons. The two rounds run in order with growing history. They provide a smoke signal, not a sustained capacity or availability estimate.

The benchmark supports 1, 5, 10, 25, 50, 100, 250 and 500 client tasks. Only 1, 5 and 10 were used. The launcher requires explicit opt-in above the conservative limits. Dataset options of 10,000 and 100,000 are unmeasured. Each historical payment also creates a transfer, two journal entries and trigger-generated records. Check free disk, CPU, memory, lock waits, connection waiters and drain duration before increasing a single parameter. Stop on unexpected errors, incomplete drains or any failed invariant. Large client counts can exceed the local connection pool and token lifetime.

To distinguish hot wallets from broad demand, use a future separate experiment with many independently funded wallet pairs. Compare queue age, status polling volume, database acquisition latency and receiver retries before adjusting worker or pool sizes. Keep delivery idempotent and reconcile monetary state after every batch. Multi-host behavior, external TLS, real brokers, horizontal scaling and production capacity remain unverified.


## Proposed production options

These options require independent tests. No replicas, broker cluster or recovery automation are prerequisites for the local path.

| Pressure | Candidate change | Cost and verification |
|---|---|---|
| Request concurrency | Load balance multiple API instances with readiness checks and graceful draining | Share signing configuration and authoritative sessions. Test token rotation and in-flight shutdown across instances |
| Connection saturation | Budget all API and worker Hikari pools together below the database limit, reserving maintenance capacity | A larger pool can worsen lock waits. Measure acquisition latency, active transactions and blocked writers |
| Read volume | Replicate to followers for historical reporting | Replica lag can hide recent payments. Keep authorization, spending decisions, immediate status and reconciliation on the primary |
| Large history | Partition append-heavy entries by time and archive cold partitions | Global uniqueness and operation lookup become harder. Check plans for cross-period statements and reversals |
| Hot profiles | Retain bounded local caching or evaluate shared Redis for nonfinancial data | Budget invalidation, expiry and cache failure. Avoid balance-based authorization from cached values |
| Backlog | Scale competing claimants independently, with per-destination concurrency limits | Watch oldest ready age, lease expiry, retries and DB utilization. Additional workers cannot parallelize one locked wallet |
| Hot wallet | Serialize work per key or apply bounded admission | Ordering two-wallet operations across partitions is hard. Preserve the transaction boundary until a recovery protocol is proven |
| Receiver outage | Back off callbacks and cap retry work per destination | Delay notifications, preserve event identity and allow inspected redelivery. Keep settlement independent |
| Database failure | Fence the old writer before promoting a replica | Synchronous replication adds latency. Asynchronous promotion can lose acknowledged commits. Quantify this risk before choosing |
| Overload | Defer charts and exports, shed low-priority traffic and retain status lookup | Reject new writes explicitly when safe persistence is unavailable. Do not acknowledge an unpersisted payment |

## Recovery exercise

1. Choose a maximum tolerable data loss (RPO) and downtime (RTO) with stakeholders. Neither is measured here.
2. Propose encrypted base backups plus continuous WAL archival with independently recoverable keys. Replication alone copies accidental deletes.
3. Restore to an isolated environment with external dispatch disabled. Check migration versions, payment-to-transfer references, balanced operations, wallet projections, cumulative reversals and pending claims.
4. Determine which callbacks might already have been delivered. Reconcile with downstream event IDs before resuming dispatch. Fence old workers and writers, then restore traffic gradually.
5. Record actual recovery time and latest recovered commit. Exercise a failed restore and credential rotation as well as successful recovery.

## Operational signals

Graph HTTP acceptance and settlement percentiles separately. Alert on sustained growth in oldest pending age, stuck claims, pool acquisition timeouts and dead-letter rate. Treat nonzero ledger mismatches as an integrity incident. Correlate request IDs with payment IDs and delivery attempts. Avoid high-cardinality metric labels and sensitive payload logging. Set thresholds from repeated representative loads, not the [small local sample](BENCHMARK_RESULTS.md).
