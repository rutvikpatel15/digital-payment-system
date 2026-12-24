BEGIN READ ONLY;
SELECT current_database(),current_user,current_setting('server_version'),has_database_privilege(current_database(),'CONNECT');
SELECT nspname,has_schema_privilege(oid,'USAGE'),has_schema_privilege(oid,'CREATE')
FROM pg_namespace WHERE nspname LIKE '%\_schema' AND nspname<>'information_schema' ORDER BY 1;
SELECT schemaname||'.'||tablename AS relation,
  has_table_privilege(format('%I.%I',schemaname,tablename),'SELECT') AS can_read,
  has_table_privilege(format('%I.%I',schemaname,tablename),'INSERT') AS can_insert,
  has_table_privilege(format('%I.%I',schemaname,tablename),'UPDATE') AS can_update
FROM pg_tables WHERE schemaname NOT IN ('information_schema','pg_catalog') ORDER BY 1;
SELECT sequence_schema,sequence_name,has_sequence_privilege(format('%I.%I',sequence_schema,sequence_name),'USAGE')
FROM information_schema.sequences;
SELECT constraint_type,count(*) FROM information_schema.table_constraints
WHERE table_schema NOT IN ('information_schema','pg_catalog') GROUP BY 1 ORDER BY 1;
SELECT count(*) AS index_count FROM pg_indexes WHERE schemaname NOT IN ('information_schema','pg_catalog');
SELECT installed_rank,version,description,success FROM auth_schema.flyway_schema_history ORDER BY 1;
SELECT role,count(*) FROM auth_schema.accounts GROUP BY role;
SELECT status,count(*) FROM transaction_schema.outbox_events GROUP BY status;
SELECT count(*) AS negative_wallets FROM wallet_schema.wallets WHERE balance<0;
SELECT count(*) AS unbalanced_operations FROM (SELECT operation_id FROM transaction_schema.ledger_entries GROUP BY operation_id HAVING sum(amount)<>0) t;
SELECT count(*) AS inconsistent_balances FROM wallet_schema.wallets w JOIN wallet_schema.wallet_balances b ON w.id=b.wallet_id WHERE w.balance<>b.available;
SELECT status,count(*) FROM payment_schema.payments GROUP BY status;
COMMIT;
