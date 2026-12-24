create table notifications(id uuid primary key,event_key varchar(255) not null unique,topic varchar(255) not null,payload text not null,delivered_at timestamptz not null);
create index idx_notifications_topic_time on notifications(topic,delivered_at desc);
