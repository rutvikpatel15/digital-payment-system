# PostgreSQL data model

The reference application uses six schemas in one database. Flyway history lives in auth_schema. Local V1 defines the core, V3 adds delivery metadata, immutable journal and audit triggers, V4 enables repeated refunds, V5 adds disputes and V6 adds webhook persistence. The service migrations have independent histories. Never apply service DDL to the local schemas.

[local V1](../backend/local-backend/src/main/resources/db/migration/V1__local_schema.sql) · [local V3](../backend/local-backend/src/main/resources/db/migration/V3__delivery.sql) · [local V4](../backend/local-backend/src/main/resources/db/migration/V4__partial_refunds.sql) · [local V5](../backend/local-backend/src/main/resources/db/migration/V5__payment_disputes.sql) · [local V6](../backend/local-backend/src/main/resources/db/migration/V6__webhook_outbox.sql) · [auth-service V1](../backend/services/auth-service/src/main/resources/db/migration/V1__auth.sql) · [ledger-service V1](../backend/services/ledger-service/src/main/resources/db/migration/V1__reconciliation.sql) · [notification-service V1](../backend/services/notification-service/src/main/resources/db/migration/V1__notifications.sql) · [payment-service V1](../backend/services/payment-service/src/main/resources/db/migration/V1__payments.sql) · [user-service V1](../backend/services/user-service/src/main/resources/db/migration/V1__profiles.sql) · [wallet-service V1](../backend/services/wallet-service/src/main/resources/db/migration/V1__wallet.sql) · [wallet-service V2](../backend/services/wallet-service/src/main/resources/db/migration/V2__deposits_and_accounts.sql)

## Relationships

The [account, wallet and webhook ER diagram](PAYMENT_FLOWS.md#selected-foreign-keys) covers the first half of the model. This view follows the posting references. The ledger uses logical operation and account IDs, so there is deliberately no invented foreign key to transfers.

~~~mermaid
erDiagram
  wallets ||--o| wallet_balances : projects
  wallets ||--o{ deposits : receives
  wallets ||--o{ payments : destination
  payments ||--o{ refunds : reverses
  payments ||--o| disputes : disputes
  transfers o|--o| payments : settles
  transfers o|--o| refunds : reverses
  wallets ||--o{ reconciliation_runs : checks
~~~

The projection is maintained by application writes. A wallet lacking its balance projection fails reconciliation. A unique transfer reference prevents reuse within the corresponding table.

## Posting example

Assume prior ledger totals and balances of INR 100 for A and INR 20 for B. Every row below represents a new operation with two signed entries.

| Movement | A entry | B entry | A balance | B balance | Payment state |
|---|---:|---:|---:|---:|---|
| Pay 30 | −30 | +30 | 70 | 50 | COMPLETED |
| Reverse 8 | +8 | −8 | 78 | 42 | PARTIALLY_REFUNDED |
| Reverse remaining 22 | +22 | −22 | 100 | 20 | REFUNDED |

The total remains 120. PaymentRepository.journal checks that both inserts succeeded. Posting code enforces equal and opposite signs. A nonzero amount check alone cannot enforce a zero sum across rows. Local monetary columns use numeric(19,2). MoneyPolicy rejects excessive scale before persistence. The signed account identifier is text so journal accounts need not all be wallet UUIDs.

## Reconciliation

~~~mermaid
flowchart LR
  Owner --> Check[WalletService.reconcile]
  Check --> Snapshot[Repeatable read]
  Snapshot --> Sum[Sum signed ledger by account_id]
  Snapshot --> Wallet[wallets.balance]
  Snapshot --> Projection[wallet_balances.available]
  Sum --> Compare{All agree}
  Wallet --> Compare
  Projection --> Compare
  Compare -->|yes| OK[Reconciled]
  Compare -->|no| Review[Investigate mismatch]
~~~

The owner-scoped read uses zero for an empty journal and compares both stored representations. It does not rewrite history. Mutation paths rely on READ COMMITTED, transaction advisory locks for request keys, payment row locks and ordered wallet locks. See [concurrency](CONCURRENCY.md).

## Transaction boundaries

WalletService handles settlement, refunds and disputes. Approval locks the dispute and payment before refunding the remainder. Insufficient recipient funds roll back approval. Rejection records the decision without moving money. A mismatch in balance update counts aborts posting. See [transaction design](CONCURRENCY.md).

## Trigger effects

- V3 immutable invokes reject_edit before ledger UPDATE or DELETE. record_status invokes audit_status after payment insertion or update of status.
- V6 payment_webhooks reacts to selected payment states and ignores unchanged status. refund_webhooks emits a refund event and a cumulative payment event for each completed reversal. Their occurrence identity uses the refund ID, permitting successive partial refunds.
- transfer_webhooks filters direct transfer keys. Internal settlement and reversal postings do not emit extra direct callbacks. enqueue_webhook writes event and delivery data in the writer transaction. HTTP happens later.

## Key and constraint inventory

Compact migration-derived inventory. PK denotes the primary key and an arrow denotes a declared reference. Types, defaults and ordinary nullable columns are omitted where possible. Local V4 replaces the original one-refund uniqueness rule. The distributed wallet V2 removes ledger foreign keys and renames the columns and index. The service name before a slash denotes a separate migration namespace.

| Table | Key columns, references, uniqueness and checks |
|---|---|
| auth_schema.accounts | `id PK; email UNIQUE; role CHECK(role IN ('CUSTOMER','ADMIN'))` |
| auth_schema.refresh_sessions | `id PK; account_id → auth_schema.accounts(id) ON DELETE CASCADE; token_hash char(64) NOT NULL UNIQUE` |
| auth_schema.roles | `code PK` |
| auth_schema.user_roles | `account_id → auth_schema.accounts(id) ON DELETE CASCADE; role_code → auth_schema.roles(code); PK(account_id,role_code)` |
| user_schema.user_profiles | `id PK → auth_schema.accounts(id) ON DELETE CASCADE` |
| wallet_schema.wallets | `id PK; owner_id UNIQUE → auth_schema.accounts(id); balance DEFAULT 0 CHECK(balance>=0)` |
| wallet_schema.wallet_balances | `wallet_id PK → wallet_schema.wallets(id) ON DELETE CASCADE; available DEFAULT 0 CHECK(available>=0)` |
| wallet_schema.beneficiaries | `id PK; owner_id → auth_schema.accounts(id); wallet_id → wallet_schema.wallets(id); UNIQUE(owner_id,wallet_id)` |
| wallet_schema.payment_limits | `owner_id PK → auth_schema.accounts(id); daily_limit CHECK(daily_limit>0)` |
| transaction_schema.transfers | `id PK; idempotency_key UNIQUE; source_wallet → wallet_schema.wallets(id); destination_wallet → wallet_schema.wallets(id); amount CHECK(amount>0); CHECK(source_wallet<>destination_wallet)` |
| transaction_schema.deposits | `id PK; idempotency_key UNIQUE; wallet_id → wallet_schema.wallets(id); amount CHECK(amount>0)` |
| transaction_schema.ledger_entries | `id PK; amount CHECK(amount<>0)` |
| transaction_schema.idempotency_keys | `key PK` |
| transaction_schema.reconciliation_runs | `id PK; wallet_id → wallet_schema.wallets(id)` |
| transaction_schema.audit_logs | `id PK` |
| transaction_schema.outbox_events | `id PK; status CHECK PENDING, PROCESSING, SUCCESS, RETRY, FAILED or DEAD_LETTER (V3)` |
| payment_schema.payments | `id PK; idempotency_key UNIQUE; source_wallet → wallet_schema.wallets(id); destination_wallet → wallet_schema.wallets(id); amount CHECK(amount>0); transfer_id → transaction_schema.transfers(id)` |
| payment_schema.refunds | `id PK; payment_id → payment_schema.payments(id); transfer_id UNIQUE → transaction_schema.transfers(id); amount CHECK(amount>0); UNIQUE(payment_id,request_key)` |
| notification_schema.notifications | `id PK; owner_id → auth_schema.accounts(id); event_key UNIQUE` |
| payment_schema.disputes | `id PK; payment_id UNIQUE → payment_schema.payments(id); reason CHECK (length(trim(reason)) > 0); status CHECK (status IN ('OPEN','APPROVED','REJECTED')); resolved_by → auth_schema.accounts(id); CHECK ((status='OPEN' AND resolved_at IS NULL AND resolved_by IS NULL AND decision IS NULL) OR (status<>'OPEN' AND resolved_at IS NOT NULL AND resolved_by IS NOT NULL AND decision IS NOT NULL))` |
| transaction_schema.webhook_subscriptions | `id PK; owner_id → auth_schema.accounts(id); destination CHECK (length(destination) BETWEEN 1 AND 1024); UNIQUE(owner_id,destination)` |
| transaction_schema.webhook_events | `id PK; owner_id → auth_schema.accounts(id); event_type CHECK (event_type IN ( 'payment.created','payment.completed','payment.failed','payment.cancelled', 'payment.partially_refunded','payment.refunded','refund.completed','wallet.transfer.completed')); UNIQUE(event_type,occurrence_id)` |
| transaction_schema.webhook_deliveries | `id PK DEFAULT gen_random_uuid(); subscription_id → transaction_schema.webhook_subscriptions(id) ON DELETE CASCADE; event_id → transaction_schema.webhook_events(id); status CHECK (status IN ('PENDING','PROCESSING','RETRY','DELIVERED','DEAD_LETTER')); attempts DEFAULT 0 CHECK (attempts>=0); cycle_attempts DEFAULT 0 CHECK (cycle_attempts>=0); CHECK ((status='PROCESSING')=(claim IS NOT NULL) AND (claim IS NULL)=(lease_until IS NULL)); UNIQUE(subscription_id,event_id)` |
| transaction_schema.webhook_attempts | `delivery_id → transaction_schema.webhook_deliveries(id) ON DELETE CASCADE; attempt CHECK (attempt>0); http_status CHECK (http_status BETWEEN 100 AND 599); PK(delivery_id,attempt)` |
| auth-service / accounts | `id PK; email unique` |
| auth-service / refresh_sessions | `id PK; account_id → accounts(id); token_hash unique` |
| ledger-service / reconciliation_runs | `id PK` |
| notification-service / notifications | `id PK; event_key unique` |
| payment-service / payments | `id PK; idempotency_key unique; amount check(amount>0); status check(status in ('PENDING','COMPLETED','FAILED','REFUNDED','RECONCILIATION_REQUIRED'))` |
| user-service / user_profiles | `id PK` |
| wallet-service / wallets | `id PK; owner_id unique; balance check(balance>=0)` |
| wallet-service / transfers | `id PK; idempotency_key unique; source_wallet → wallets(id); destination_wallet → wallets(id); amount check(amount>0)` |
| wallet-service / ledger_entries | `id PK, operation_id and account_id have no FK after V2` |
| wallet-service / outbox_events | `id PK` |
| wallet-service / deposits | `id PK; idempotency_key unique; wallet_id → wallets(id); amount check(amount > 0)` |

## Explicit indexes

Primary and unique constraints also supply indexes. Time-ordered indexes support history, partial predicates constrain queue scans, and operation indexes support journal lookup. Review [measured plans](DATABASE_OPTIMIZATION.md) before adding overlapping indexes.

- local · `INDEX idx_refresh_account ON auth_schema.refresh_sessions(account_id)`
- local · `INDEX idx_refresh_expiry ON auth_schema.refresh_sessions(expires_at)`
- local · `INDEX idx_transfers_source_time ON transaction_schema.transfers(source_wallet,created_at DESC)`
- local · `INDEX idx_ledger_operation ON transaction_schema.ledger_entries(operation_id)`
- local · `INDEX idx_ledger_account ON transaction_schema.ledger_entries(account_id,created_at DESC)`
- local · `INDEX idx_reconciliation_wallet_time ON transaction_schema.reconciliation_runs(wallet_id,checked_at DESC)`
- local · `INDEX idx_audit_time ON transaction_schema.audit_logs(occurred_at DESC)`
- local · `INDEX idx_outbox_pending ON transaction_schema.outbox_events(created_at) WHERE published_at IS NULL`
- local · `INDEX idx_payment_source_time ON payment_schema.payments(source_wallet,created_at DESC)`
- local · `INDEX idx_notification_owner ON notification_schema.notifications(owner_id,delivered_at DESC)`
- local · `INDEX ix_ready ON transaction_schema.outbox_events(status,available_at)`
- local · `INDEX ix_inbox ON notification_schema.notifications(owner_id,delivered_at DESC)`
- local · `UNIQUE INDEX ix_payment_transfer ON payment_schema.payments(transfer_id)`
- local · `INDEX ix_incoming ON transaction_schema.transfers(destination_wallet,created_at DESC)`
- local · `INDEX disputes_open ON payment_schema.disputes(created_at,id) WHERE status='OPEN'`
- local · `INDEX webhook_ready ON transaction_schema.webhook_deliveries(due_at,id) WHERE status IN ('PENDING','RETRY')`
- local · `INDEX webhook_expired ON transaction_schema.webhook_deliveries(lease_until) WHERE status='PROCESSING'`
- local · `INDEX webhook_history ON transaction_schema.webhook_deliveries(subscription_id,created_at DESC,id)`
- auth-service · `index idx_refresh_account on refresh_sessions(account_id)`
- auth-service · `index idx_refresh_expiry on refresh_sessions(expires_at)`
- ledger-service · `index idx_reconciliation_wallet_time on reconciliation_runs(wallet_id,checked_at desc)`
- notification-service · `index idx_notifications_topic_time on notifications(topic,delivered_at desc)`
- payment-service · `index idx_payments_source_created on payments(source_wallet,created_at desc)`
- wallet-service · `index idx_transfers_created on transfers(created_at desc)`
- wallet-service · `index idx_ledger_operation on ledger_entries(operation_id)`
- wallet-service · `index idx_outbox_pending on outbox_events(id) where published_at is null`
- wallet-service · `index idx_deposits_wallet_created on deposits(wallet_id, created_at desc)`

## Historical catalog inspection before V6

The figures below predate the four webhook tables. They are historical observations only. The current inventory above comes from tracked migrations.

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
