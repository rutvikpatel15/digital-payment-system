CREATE SCHEMA IF NOT EXISTS auth_schema;
CREATE SCHEMA IF NOT EXISTS user_schema;
CREATE SCHEMA IF NOT EXISTS wallet_schema;
CREATE SCHEMA IF NOT EXISTS payment_schema;
CREATE SCHEMA IF NOT EXISTS transaction_schema;
CREATE SCHEMA IF NOT EXISTS notification_schema;

CREATE TABLE auth_schema.accounts (
 id uuid PRIMARY KEY, email varchar(254) NOT NULL UNIQUE, password_hash varchar(255) NOT NULL,
 role varchar(32) NOT NULL CHECK(role IN ('CUSTOMER','ADMIN')), created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE auth_schema.refresh_sessions (
 id uuid PRIMARY KEY, account_id uuid NOT NULL REFERENCES auth_schema.accounts(id) ON DELETE CASCADE,
 token_hash char(64) NOT NULL UNIQUE, expires_at timestamptz NOT NULL, revoked boolean NOT NULL DEFAULT false
);
CREATE INDEX idx_refresh_account ON auth_schema.refresh_sessions(account_id);
CREATE INDEX idx_refresh_expiry ON auth_schema.refresh_sessions(expires_at);
CREATE TABLE auth_schema.roles (code varchar(32) PRIMARY KEY);
INSERT INTO auth_schema.roles(code) VALUES('CUSTOMER'),('ADMIN');
CREATE TABLE auth_schema.user_roles (
 account_id uuid NOT NULL REFERENCES auth_schema.accounts(id) ON DELETE CASCADE,
 role_code varchar(32) NOT NULL REFERENCES auth_schema.roles(code), PRIMARY KEY(account_id,role_code)
);
CREATE TABLE user_schema.user_profiles (
 id uuid PRIMARY KEY REFERENCES auth_schema.accounts(id) ON DELETE CASCADE,
 display_name varchar(120) NOT NULL, phone varchar(30), updated_at timestamptz NOT NULL DEFAULT now(), version bigint NOT NULL DEFAULT 0
);
CREATE TABLE wallet_schema.wallets (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL UNIQUE REFERENCES auth_schema.accounts(id),
 balance numeric(19,2) NOT NULL DEFAULT 0 CHECK(balance>=0), version bigint NOT NULL DEFAULT 0
);
CREATE TABLE wallet_schema.wallet_balances (
 wallet_id uuid PRIMARY KEY REFERENCES wallet_schema.wallets(id) ON DELETE CASCADE,
 available numeric(19,2) NOT NULL DEFAULT 0 CHECK(available>=0), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE wallet_schema.beneficiaries (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL REFERENCES auth_schema.accounts(id),
 wallet_id uuid NOT NULL REFERENCES wallet_schema.wallets(id), nickname varchar(80) NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(owner_id,wallet_id)
);
CREATE TABLE wallet_schema.payment_limits (
 owner_id uuid PRIMARY KEY REFERENCES auth_schema.accounts(id), daily_limit numeric(19,2) NOT NULL CHECK(daily_limit>0)
);
CREATE TABLE transaction_schema.transfers (
 id uuid PRIMARY KEY, idempotency_key varchar(255) NOT NULL UNIQUE,
 source_wallet uuid NOT NULL REFERENCES wallet_schema.wallets(id),
 destination_wallet uuid NOT NULL REFERENCES wallet_schema.wallets(id),
 amount numeric(19,2) NOT NULL CHECK(amount>0), created_at timestamptz NOT NULL DEFAULT now(),
 CHECK(source_wallet<>destination_wallet)
);
CREATE INDEX idx_transfers_source_time ON transaction_schema.transfers(source_wallet,created_at DESC);
CREATE TABLE transaction_schema.deposits (
 id uuid PRIMARY KEY, idempotency_key varchar(255) NOT NULL UNIQUE, wallet_id uuid NOT NULL REFERENCES wallet_schema.wallets(id),
 amount numeric(19,2) NOT NULL CHECK(amount>0), created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE transaction_schema.ledger_entries (
 id uuid PRIMARY KEY, operation_id uuid NOT NULL, account_id varchar(64) NOT NULL,
 amount numeric(19,2) NOT NULL CHECK(amount<>0), created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_ledger_operation ON transaction_schema.ledger_entries(operation_id);
CREATE INDEX idx_ledger_account ON transaction_schema.ledger_entries(account_id,created_at DESC);
CREATE TABLE transaction_schema.idempotency_keys (
 key varchar(255) PRIMARY KEY, request_hash char(64) NOT NULL, resource_type varchar(32) NOT NULL,
 resource_id uuid, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE transaction_schema.reconciliation_runs (
 id uuid PRIMARY KEY, wallet_id uuid NOT NULL REFERENCES wallet_schema.wallets(id),
 reconciled boolean NOT NULL, checked_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_reconciliation_wallet_time ON transaction_schema.reconciliation_runs(wallet_id,checked_at DESC);
CREATE TABLE transaction_schema.audit_logs (
 id uuid PRIMARY KEY, actor_id uuid, action varchar(80) NOT NULL, resource_id uuid,
 details jsonb NOT NULL DEFAULT '{}'::jsonb, occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_time ON transaction_schema.audit_logs(occurred_at DESC);
CREATE TABLE transaction_schema.outbox_events (
 id uuid PRIMARY KEY, topic varchar(255) NOT NULL, event_key varchar(255) NOT NULL,
 payload jsonb NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), published_at timestamptz
);
CREATE INDEX idx_outbox_pending ON transaction_schema.outbox_events(created_at) WHERE published_at IS NULL;
CREATE TABLE payment_schema.payments (
 id uuid PRIMARY KEY, idempotency_key varchar(255) NOT NULL UNIQUE,
 source_wallet uuid NOT NULL REFERENCES wallet_schema.wallets(id), destination_wallet uuid NOT NULL REFERENCES wallet_schema.wallets(id),
 amount numeric(19,2) NOT NULL CHECK(amount>0), status varchar(32) NOT NULL,
 transfer_id uuid REFERENCES transaction_schema.transfers(id), created_at timestamptz NOT NULL DEFAULT now(), version bigint NOT NULL DEFAULT 0
);
CREATE INDEX idx_payment_source_time ON payment_schema.payments(source_wallet,created_at DESC);
CREATE TABLE payment_schema.refunds (
 id uuid PRIMARY KEY, payment_id uuid NOT NULL UNIQUE REFERENCES payment_schema.payments(id),
 transfer_id uuid UNIQUE REFERENCES transaction_schema.transfers(id), amount numeric(19,2) NOT NULL CHECK(amount>0),
 status varchar(32) NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE notification_schema.notifications (
 id uuid PRIMARY KEY, owner_id uuid REFERENCES auth_schema.accounts(id), event_key varchar(255) NOT NULL UNIQUE,
 topic varchar(255) NOT NULL, payload text NOT NULL, delivered_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_notification_owner ON notification_schema.notifications(owner_id,delivered_at DESC);
