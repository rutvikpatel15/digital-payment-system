# Local data model

~~~mermaid
erDiagram
 accounts ||--o| wallets : owns
 wallets ||--o{ transfers : sends
 payments ||--o{ refunds : reverses
 wallets ||--o{ deposits : receives
~~~

Flyway uses auth_schema.flyway_schema_history. V1 owns the base tables. V3 adds delivery metadata and audit triggers. UUIDs identify records. Monetary values are numeric(19,2). Service deployments have separate migrations. Never apply them to these schemas.

- auth_schema.accounts
- auth_schema.refresh_sessions
- auth_schema.roles
- auth_schema.user_roles
- user_schema.user_profiles
- wallet_schema.wallets
- wallet_schema.wallet_balances
- wallet_schema.beneficiaries
- wallet_schema.payment_limits
- transaction_schema.transfers
- transaction_schema.deposits
- transaction_schema.ledger_entries
- transaction_schema.idempotency_keys
- transaction_schema.reconciliation_runs
- transaction_schema.audit_logs
- transaction_schema.outbox_events
- payment_schema.payments
- payment_schema.refunds
- notification_schema.notifications

V4 replaces one refund per payment with a unique payment and request key pair. The payment row serializes the remaining amount check.

## Local transaction boundaries

WalletService handles settlement, refunds and disputes. PaymentRepository.lockFunds acquires both wallet locks in UUID order and reads spend after locking. PaymentRepository.post updates the two balances and their available amounts, then inserts both ledger entries together. A mismatch in the update counts aborts the transaction. The worker calls the service directly inside its delivery transaction.
 
 Flyway V5 adds payment_schema.disputes with a unique payment reference. The source owner can open a case for a completed or partially refunded payment. Approval locks the case and payment and refunds the remaining balance through the original reversal path. Insufficient recipient funds roll the approval back. Rejection records the reviewer and decision without moving money.

## PostgreSQL 18.4 catalog inspection

Payment used the installed PostgreSQL 18.4 service on port 5435.

| Measure | Result |
|---|---|
| Application tables, including Flyway | 21 |
| Primary keys | 21 |
| Foreign keys | 21 |
| Unique constraints | 11 |
| Check constraints including nullability | 113 |
| Indexes | 48 |
| Visible sequences | 0 |
| Successful main database migrations | 1, 3, 4, 5 |

All listed tables were visible with SELECT, INSERT and UPDATE privileges for the respective application and test logins. Trigger and constraint enforcement still applies. There were no application sequences to exercise. The test profile omits local-only seed migrations.

- `auth_schema.accounts`
- `auth_schema.flyway_schema_history`
- `auth_schema.refresh_sessions`
- `auth_schema.roles`
- `auth_schema.user_roles`
- `notification_schema.notifications`
- `payment_schema.disputes`
- `payment_schema.payments`
- `payment_schema.refunds`
- `transaction_schema.audit_logs`
- `transaction_schema.deposits`
- `transaction_schema.idempotency_keys`
- `transaction_schema.ledger_entries`
- `transaction_schema.outbox_events`
- `transaction_schema.reconciliation_runs`
- `transaction_schema.transfers`
- `user_schema.user_profiles`
- `wallet_schema.beneficiaries`
- `wallet_schema.payment_limits`
- `wallet_schema.wallet_balances`
- `wallet_schema.wallets`

Daily spend is read after both wallet locks. A beneficiary points to a wallet. Reversals need recipient funds. A pending cancellation can race with settlement, so callers must re-read the payment.
