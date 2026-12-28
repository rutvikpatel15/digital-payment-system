# System design interview guide

Use the [diagram directory](HIGH_LEVEL_DESIGN.md#diagram-directory) while speaking. Start by clarifying whether the interviewer wants simulated internal transfers or a real external rail. Only the first is implemented.

## Two-minute explanation

“I would start with the failure that matters most to a customer. They pressed Pay, their HTTP request timed out, and they need to know whether it is safe to retry. In this simulator the client keeps one key for that order. The backend checks the movement against the stored intent. A matching replay returns the same payment ID.

The first transaction persists a pending payment and a job. The API returns 202, so the caller can track acceptance separately from completion. A worker locks the payment and both wallets in a consistent order. It checks funds and the daily limit, writes opposite ledger entries and updates balances in one transaction. If an unexpected error occurs, the database rolls those changes back.

A refund is another transfer in the opposite direction. That gives the customer a statement and gives an engineer an audit trail. Signed notifications are independent of settlement. A receiver might receive an event twice, so it verifies the signature and deduplicates the event ID.

The most useful lesson came from testing. Correct wallet ordering alone did not prevent a conflict with foreign-key validation. Changing the PostgreSQL wallet lock fixed the observed conflict. I would demonstrate the isolated reproduction and the verified balances before discussing larger deployment options.”

## Five-minute explanation

Use the first two minutes above. Then walk through three one-minute examples.

- **Minute three, trace money.** Draw A with 100 and B with 20. Pay 30, then reverse 8 and 22. Show the final 100 and 20, three operation IDs and six signed rows. Explain why replaying the first refund after the last one returns the stored result. Ask what should happen if B already spent the money. The implemented reversal requires funds.
- **Minute four, inject a failure.** Stop after a worker claims a job. Explain how token and expiry protect the second worker. Contrast a failed internal transaction with an HTTP callback whose response vanished after the receiver committed. Only the latter needs downstream deduplication. Show how to trace the request ID, payment ID and event ID.
- **Minute five, discuss evidence.** Walk through [the ten-client comparison](BENCHMARK_RESULTS.md). Faster polling reduced observed completion time while raising CPU consumption and acceptance latency. Explain why a ten-observation P99 is just the maximum. End with an explicit boundary. The local path was exercised against isolated PostgreSQL. A separately deployed fleet still needs failover and security tests.

## Fifteen-minute whiteboard walkthrough

| Time | Draw and explain | Question to invite |
|---|---|---|
| 0–2 | Context, supported users, simulated balances, ownership and the meaning of 202 | Is success defined at acceptance or settlement? |
| 2–4 | Two wallets, payment, transfer and ledger. Annotate unique keys and the boundary of each commit | Which writes must survive together? |
| 4–6 | Replay after a lost response and the cancellation race | Can a completed payment be cancelled? |
| 6–8 | Opposite directions, implicit foreign-key locks and the Phase 7 regression | What if the destination is referenced concurrently? |
| 8–10 | Partial refund and full remainder, insufficient reversal funds and dispute approval | Where does the original transfer go? |
| 10–12 | Outbox claim, expired lease, failed callback and receiver inbox | Where can a duplicate still occur? |
| 12–14 | Calculate one million DAU using [explicit assumptions](CAPACITY_ESTIMATION.md). Separate peak requests, payment writes and job drains | What changes with a single hot merchant? |
| 14–15 | Explain the test evidence, remaining unknowns and proposed restore rehearsal | How would you prove recovery before adding traffic? |

## Questions and answers

### 1. How would you design a digital payment system?

Define an authoritative posting boundary before splitting services. Here one PostgreSQL transaction can change both wallets and journal entries. The API separately records intent and exposes a queryable state. External clearing would need its own reconciliation and settlement model.

### 2. How do you prevent duplicate payments?

Serialize the key lookup, store a unique key and compare both wallet IDs and the numeric amount. A matching replay returns the prior payment. A changed intent is rejected. A new key is a new business request.

### 3. How do you prevent double spending?

Acquire wallet locks before authorizing. Read the daily total after both locks, check current funds and post inside that transaction. Submission alone does not reserve funds. Two accepted requests can have different settlement outcomes.

### 4. How do concurrent requests interact?

Competing settlements serialize on the payment row. Transfers sharing a wallet contend on that wallet. Other pairs can progress, subject to database resources. SKIP LOCKED is for choosing work, never for skipping a required balance.

### 5. What happens on timeout?

A missing response does not reveal whether commit occurred. If the ID is known, query it. Otherwise resubmit the same intent with its original key. Stop polling at a deadline and surface uncertainty rather than assuming failure.

### 6. How do partial refunds work?

Under the payment lock, check prior refund identity first. Sum previous reversals and refuse an amount greater than the remainder. Post the reverse movement and update state together. A missing amount selects the remainder.

### 7. How do you establish ledger consistency?

Use signed pairs with one operation ID and check insert counts. Compare the journal sum with both stored balance projections at a consistent snapshot. Independently test net-zero operations. A balanced global sum alone could hide a wrong recipient.

### 8. How do failed transactions recover?

An unexpected runtime failure rolls back local posting. A guarded retry transaction updates job metadata. An expected decline can commit FAILED. Investigate exhausted work before redelivery because a terminal payment may already exist.

### 9. Why a transactional outbox?

It eliminates the gap between committing an order and recording its work. It introduces polling, backlog and retention costs. It cannot make a remote HTTP exchange atomic.

### 10. How should a receiver handle duplicate webhooks?

Verify original bytes, timestamp and signature. Persist a unique event ID with the receiver effect. A payment ID is too coarse because multiple refunds legitimately share it. Check current state when delivery order is ambiguous.

### 11. How would you scale to millions of users?

Estimate traffic, fan-out and retention separately. Measure contention and pool waits. Add stateless API replicas and independently limited workers first if those tiers saturate. Keep authoritative writes together until a partition design handles cross-wallet recovery.

### 12. How do you prevent database deadlocks?

Order wallet locks, keep transactions short and inspect implicit locks. The observed foreign-key conflict required FOR NO KEY UPDATE for non-key balance changes. This does not prove all possible deadlocks are eliminated.

### 13. What happens if PostgreSQL fails?

Stop accepting writes without durable persistence. In a proposed replicated system fence the old primary, verify recovery position and reconcile uncertain commits. Inspect delivery history before resuming dispatch. Failover has not been demonstrated here.

### 14. Why PostgreSQL over a NoSQL store?

The access pattern requires multi-row atomicity, cross-record constraints, explicit lock modes and statement queries. PostgreSQL supplies these directly. An alternative transactional store could work if it preserves those semantics and supports operational reconciliation.

### 15. When would Kafka or Redis help?

Kafka can decouple several independent event consumers that require replay. The optional wallet publisher illustrates this. Redis could support shared rate budgets or metadata caching. Neither would replace authoritative balance checks or remove the need for idempotency.

### 16. What limitations would you disclose?

The deployment shares a write database. Profiles are cached per process. Direct service security differs from the local API. Benchmark rounds are small and single-host. Cross-host recovery and sustained capacity remain unproven. There are no real banking integrations.
