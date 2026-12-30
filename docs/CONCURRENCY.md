# Concurrent requests

WalletService creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.

LocalEvents.deliver dispatches two worker tasks by default, configurable through jobs.workers (1 to 3) and jobs.batch (1 to 100). Hikari limits the process to four connections. An UPDATE selects an eligible row with FOR UPDATE SKIP LOCKED, writes a random claim token and starts a 45-second lease. The handler locks the row again and checks the claim token and lease deadline inside the transaction covering the business effect, inbox insert and SUCCESS marker. A crash before commit leaves a lease that another poll can reclaim.
 
 A runtime failure schedules exponential backoff plus zero to three seconds of jitter. Attempt six moves the row to DEAD_LETTER. Inspect the admin queue and error_message before intervening. Successful rows age out after 30 days. Repeated delivery is possible. The unique notification event key and business record state protect repeat effects. A permanently failed notification needs manual review.

## Observed invariants

Twenty competing transfers against ten units produced ten successful debits. Both wallets reconciled. The load suite checks final payment counts separately from acceptance and drains the outbox before moving to the next batch. The final synthetic workload covered 660 operations with a concurrency ceiling of 100. See [timings](../PERFORMANCE_REPORT.md).


## Which race does each lock prevent?

| Race | Serialization point | Result |
|---|---|---|
| Two identical submissions | PaymentRepository.lockKey calls pg_advisory_xact_lock on hashtextextended of the key | Second caller reads the committed intent. A hash collision can cause extra waiting. Unique keys remain the backstop |
| Different requests from one balance | lockFunds orders both wallet UUIDs using Java comparison | Check available funds and daily spend under the locks. Read spend in a separate READ COMMITTED statement after waiting |
| Cancellation and settlement | Payment row lock and pending-state check | Whichever commits first determines whether a new posting is allowed |
| Two reversals | Payment lock and unique payment_id plus request_key | Sum prior refunds after locking. Calculate remaining amount from the authoritative rows |
| Expired worker versus new claimant | Token, status and lease guards | A stale acknowledgement must not overwrite the new claim |

The local balance version is incremented on change. It is not a compare-and-swap authorization check. Blocking row locks provide pessimistic exclusion. An optimistic design would have to retry the whole decision on a failed version predicate, including limits and the other wallet.

## Direct wallet transfer

~~~mermaid
sequenceDiagram
  participant C as WalletController
  participant W as WalletService
  participant P as PaymentProcessing
  participant R as PaymentRepository
  C->>W: transfer with JWT and key
  W->>P: transfer with direct prefix
  P->>R: lockKey and transferForKey
  alt Existing identical movement
    P-->>W: Return original transfer
  else New
    P->>R: lockFunds in UUID order
    P->>P: MoneyPolicy.authorize
    P->>R: post and enqueue
    R-->>W: Transfer inside facade transaction
  end
  W-->>C: Return after successful commit
~~~

## Concurrent settlement

~~~mermaid
sequenceDiagram
  participant A as First handler
  participant D as Payment row
  participant B as Competing settlement
  A->>D: Lock pending payment
  B->>D: Wait for lock
  A->>D: Post with payment-derived key and commit
  D-->>B: Return completed state
  B->>B: Skip transfer
~~~

If A rolls back, B can observe PENDING and proceed. See the [opposite-direction transfer](PAYMENT_FLOWS.md#two-writers-opposite-directions) for the nested wallet locks.

## Refund serialization

~~~mermaid
sequenceDiagram
  participant C as Caller
  participant W as WalletService
  participant P as PaymentProcessing
  participant D as PostgreSQL
  C->>W: Refund with optional amount
  W->>D: Lock payment
  W->>P: refund with locked row
  P->>D: Find refund by payment and key
  alt Already succeeded
    P-->>C: Replay if amount agrees
  else New reversal
    P->>D: Sum previous refunds
    P->>P: Check state and remainder
    P->>D: Reverse transfer and record refund
    D-->>C: Commit through facade
  end
~~~

A partial key must be nonblank and at most 120 characters before the partial- prefix. Omitting amount selects the remaining key. Lookup precedes the refundable-state check so a completed replay still works. If a full refund wins, a fresh partial must fail. If a partial wins, the full request reverses only the remainder.

## Rollback and recovery

~~~mermaid
flowchart LR
  Locked[Locked payment] --> Policy{Authorized}
  Policy -->|decline| Fail[Commit FAILED without posting]
  Policy -->|yes| Post[Write transfer, balances and journal]
  Post -->|success| Commit[Commit settlement]
  Post -->|unexpected failure| Rollback[Rollback transaction]
  Rollback --> Retry[Separate guarded retry update]
~~~

This diagram applies to internal settlement. A failed direct transfer instead returns an error to its caller. Do not catch an unexpected database exception as a business decline.

## Phase 7 deadlock

In the five-client pilot a payment insert needed foreign-key KEY SHARE on wallet rows. A competing posting used FOR UPDATE, conflicting with those references. Sorting the explicit locks did not order locks already taken by referential integrity checks. PaymentRepository.lockFunds now uses FOR NO KEY UPDATE because posting changes balance and version, never the referenced wallet key. It still excludes other writers while permitting KEY SHARE. Other lock cycles remain possible.

[PostingIntegrationTest](../backend/local-backend/src/test/java/com/rutvik/payment/local/PostingIntegrationTest.java) includes walletPostingCanProceedDuringForeignKeyValidation. A transaction holds a key-share reference while a transfer completes and both balances are checked. See [database findings](DATABASE_OPTIMIZATION.md).

## Interruption and thread safety

LocalEvents uses a fixed pool with a Java 21 virtual-thread factory. WebhookWorker dispatches virtual threads with bounded batches. JDBC connections and locks remain scarce. Never share a transaction-bound connection across workers. WebhookWorker records interrupted sends before restoring interruption to protect JDBC bookkeeping. If shutdown prevents acknowledgement, the lease remains the recovery mechanism. At the SDK boundary share configured clients, keep request keys per intent and close only after in-flight calls complete.


## Reproducing the branch-count variation

Two unmodified isolated Phase 10 runs at cda68f2 passed all Java tests. Compare JaCoCo XML by module, package, source file and line. Comparing only filenames would confuse the two WalletService classes. Save the XML before running again because verification overwrites it.

| Observation | Distributed wallet | Local backend | Aggregate branches |
|---|---:|---:|---:|
| Phase 8 recorded | — | — | 537/600 (89.50%) |
| Phase 9 saved report | 61/74 | 405/458 | 533/600 (88.83%) |
| Phase 10 first run | 65/74 | 406/458 | 538/600 (89.67%) |
| Phase 10 repeat | 61/74 | 405/458 | 533/600 (88.83%) |

1. [Distributed WalletService](../backend/services/wallet-service/src/main/java/com/rutvik/payment/wallet/service/WalletService.java) lines 30, 31, 34 and 35 each covered two outcomes on the first run and one on repeat. All four ternaries depend on source versus destination ordering. The [entity constructor](../backend/services/wallet-service/src/main/java/com/rutvik/payment/wallet/entity/Wallet.java) generates random UUIDs. The [integration tests](../backend/services/wallet-service/src/test/java/com/rutvik/payment/wallet/ConcurrentTransferIntegrationTest.java) create wallets at runtime. Multiple tested transfers can therefore share one ordering.
2. [Local PaymentProcessing](../backend/local-backend/src/main/java/com/rutvik/payment/local/PaymentProcessing.java) line 94 covered both refund eligibility outcomes, then one. In PostingIntegrationTest.fullAndPartialRefundSerialize the full reversal can finish before the new partial request. That path rejects a fresh partial against REFUNDED. The other ordering allows a partial followed by the remainder. The final balance and cumulative reversal assertions should hold in either case.

The four wallet outcomes explain a four-branch swing independently of the fifth. No archived Phase 8 per-line XML was available to prove its exact path combination. Phase 12 added bothUuidOrderingsDebitTheActualSender and freshPartialAfterFullReversalCannotPostAnotherTransfer alongside the original races. They exercise both orderings and the fresh rejection path without changing exclusions.
