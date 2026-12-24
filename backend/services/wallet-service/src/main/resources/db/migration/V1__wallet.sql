create table wallets(id uuid primary key,owner_id uuid not null unique,balance numeric(19,2) not null check(balance>=0),version bigint not null);
create table transfers(id uuid primary key,idempotency_key varchar(255) not null unique,source_wallet uuid not null references wallets(id),destination_wallet uuid not null references wallets(id),amount numeric(19,2) not null check(amount>0),created_at timestamptz not null);
create index idx_transfers_created on transfers(created_at desc);
create table ledger_entries(id uuid primary key,transfer_id uuid not null references transfers(id),wallet_id uuid not null references wallets(id),amount numeric(19,2) not null);
create index idx_ledger_transfer on ledger_entries(transfer_id);
create table outbox_events(id uuid primary key,topic varchar(255) not null,event_key varchar(255) not null,payload text not null,published_at timestamptz);
create index idx_outbox_pending on outbox_events(id) where published_at is null;
