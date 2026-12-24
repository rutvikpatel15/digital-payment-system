# Digital Payment System

## 30 seconds

I built a single-process Java 21 application to demonstrate transactional consistency on a small Windows machine. PostgreSQL handles business records and durable background work.

## Two-minute walkthrough

WalletService creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.

## Five-minute technical walkthrough

LocalEvents.deliver dispatches two worker tasks by default, configurable through jobs.workers (1 to 3) and jobs.batch (1 to 100). Hikari limits the process to four connections. An UPDATE selects an eligible row with FOR UPDATE SKIP LOCKED, writes a random claim token and starts a 45-second lease. The handler locks the row again and checks the claim token and lease deadline inside the transaction covering the business effect, inbox insert and SUCCESS marker. A crash before commit leaves a lease that another poll can reclaim.
 
 A runtime failure schedules exponential backoff plus zero to three seconds of jitter. Attempt six moves the row to DEAD_LETTER. Inspect the admin queue and error_message before intervening. Successful rows age out after 30 days. Repeated delivery is possible. The unique notification event key and business record state protect repeat effects. A permanently failed notification needs manual review.

Explain the locks and rollback paths using WalletService and PaymentRepository, then trace a failure between claim and commit. Show the EXPLAIN exercise before discussing indexes. Consult the measured load and fault results in TEST_REPORT.md and PERFORMANCE_REPORT.md.

## Demonstration script

A simulated deposit of INR 25 funded a payment of INR 10. Two POSTs with the same key returned one payment ID. The HTTP check waited for COMPLETED, verified INR 15 remaining, downloaded a PDF and CSV, repeated a partial refund with the same key and refunded the remainder. After restart PostgreSQL showed REFUNDED, INR 25 available, INR 10 refunded and zero net movement across the original ledger pair.

The real browser registered two customers, saved a beneficiary, deposited simulated funds, sent a payment and refunded it. Describe the observed result alongside the [test scope](../TEST_REPORT.md). Daily spend is read after both wallet locks. A beneficiary points to a wallet. Reversals need recipient funds. A pending cancellation can race with settlement, so callers must re-read the payment.
