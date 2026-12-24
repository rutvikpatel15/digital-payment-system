# Concurrent requests

WalletService creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.

LocalEvents.deliver dispatches two worker tasks by default, configurable through jobs.workers (1 to 3) and jobs.batch (1 to 100). Hikari limits the process to four connections. An UPDATE selects an eligible row with FOR UPDATE SKIP LOCKED, writes a random claim token and starts a 45-second lease. The handler locks the row again and checks the claim token and lease deadline inside the transaction covering the business effect, inbox insert and SUCCESS marker. A crash before commit leaves a lease that another poll can reclaim.
 
 A runtime failure schedules exponential backoff plus zero to three seconds of jitter. Attempt six moves the row to DEAD_LETTER. Inspect the admin queue and error_message before intervening. Successful rows age out after 30 days. Repeated delivery is possible. The unique notification event key and business record state protect repeat effects. A permanently failed notification needs manual review.

## Observed invariants

Twenty competing transfers against ten units produced ten successful debits. Both wallets reconciled. The load suite checks final payment counts separately from acceptance and drains the outbox before moving to the next batch. The final synthetic workload covered 660 operations with a concurrency ceiling of 100. See [timings](../PERFORMANCE_REPORT.md).
