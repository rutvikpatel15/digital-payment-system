create table reconciliation_runs(id uuid primary key,wallet_id uuid not null,reconciled boolean not null,checked_at timestamptz not null);
create index idx_reconciliation_wallet_time on reconciliation_runs(wallet_id,checked_at desc);
