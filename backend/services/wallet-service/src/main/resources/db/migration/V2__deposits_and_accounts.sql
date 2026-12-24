alter table ledger_entries drop constraint ledger_entries_transfer_id_fkey;
alter table ledger_entries drop constraint ledger_entries_wallet_id_fkey;
alter table ledger_entries rename column transfer_id to operation_id;
alter table ledger_entries rename column wallet_id to account_id;
alter table ledger_entries alter column account_id type varchar(64) using account_id::text;
alter index idx_ledger_transfer rename to idx_ledger_operation;

create table deposits (
  id uuid primary key,
  idempotency_key varchar(255) not null unique,
  wallet_id uuid not null references wallets(id),
  amount numeric(19,2) not null check(amount > 0),
  created_at timestamptz not null
);
create index idx_deposits_wallet_created on deposits(wallet_id, created_at desc);
