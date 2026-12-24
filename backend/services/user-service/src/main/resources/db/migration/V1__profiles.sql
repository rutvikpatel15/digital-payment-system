create table user_profiles(id uuid primary key,display_name varchar(120) not null,phone varchar(30),updated_at timestamptz not null,version bigint not null);
