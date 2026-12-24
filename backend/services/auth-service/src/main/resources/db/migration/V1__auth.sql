create table accounts(id uuid primary key,email varchar(254) not null unique,password_hash varchar(255) not null,role varchar(32) not null,created_at timestamptz not null);
create table refresh_sessions(id uuid primary key,account_id uuid not null references accounts(id),token_hash varchar(64) not null unique,expires_at timestamptz not null,revoked boolean not null default false);
create index idx_refresh_account on refresh_sessions(account_id);
create index idx_refresh_expiry on refresh_sessions(expires_at);
