# PostgreSQL 18 benchmark findings

## Deadlock found during the pilot

Five concurrent opposite-direction clients reproduced a PostgreSQL deadlock. A payment insert's foreign-key checks requested KEY SHARE on a wallet while an overlapping posting took FOR UPDATE on the two wallet rows. The conflicting acquisition orders formed a cycle. The server aborted a transaction and the API returned HTTP 500. The harness failed the run. The failed pilot is excluded from throughput comparisons.

PaymentRepository.lockFunds now takes FOR NO KEY UPDATE in the existing sorted UUID order. This protects balance changes against competing writers and is compatible with foreign-key KEY SHARE. The posting updates balances and versions, leaving wallet IDs untouched. Payment and dispute state locks remain unchanged. The post-lock daily-spend query remains a separate READ COMMITTED statement. PostingIntegrationTest holds a key-share lock on a destination while a second transaction completes a transfer and verifies both ledger projections.

## Execution plans

EXPLAIN (ANALYZE, BUFFERS) at the end of each comparison run. Times in ms, one plan sample per query, including 1,000 imported payments and 60 measured journeys on two wallets.

| Query | 1500 ms poll | 200 ms poll | Baseline plan |
|---|---:|---:|---|
| Balance | 0.025 | 0.049 | Sequential scan of two wallets |
| Transfer history | 0.274 | 1.289 | Sequential scan and top-N heapsort |
| Ledger | 0.123 | 0.318 | idx_ledger_account and incremental sort |
| Payment history, offset 200 | 0.170 | 0.409 | idx_payment_source_time and incremental sort |
| Statement, offset 200 | 0.292 | 0.959 | idx_ledger_account and incremental sort |
| Aggregate reconciliation | 1.302 | 4.896 | Full ledger scan and wallet join |
| Internal claim candidate | 0.098 | 0.357 | Sequential scan of drained outbox |
| Webhook claim candidate | 0.179 | 0.329 | Subscription and delivery scans, no ready event |

The history predicate matches both wallets across the whole synthetic dataset. Sequential access is plausible with this distribution. Existing composite indexes supply the leading sort fields on paged reads. Adding ID as a trailing index key or replacing OFFSET requires evidence from deeper pages and more owners. The statement plan uses the empty search case. Claim plans reproduce eligibility, ordering and SKIP LOCKED on a drained queue. They do not time the full update or a busy backlog. The reconciliation plan measures aggregate journal sums. Exact projection correctness is separately checked by the application.

No indexes or applied migrations changed. Plan timings varied substantially between processes. They do not establish a causal SQL improvement from worker tuning. Before adding indexes, compare buffers, write overhead, rows removed, and sort spills across a wider owner distribution.
