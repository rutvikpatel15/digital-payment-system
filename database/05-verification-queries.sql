-- Connect to digital_payment_db.
SELECT current_database(), current_user, current_setting('server_version') AS server_version, inet_server_port() AS port;
SELECT schema_name FROM information_schema.schemata WHERE schema_name IN ('auth_schema','user_schema','wallet_schema','payment_schema','transaction_schema','notification_schema') ORDER BY schema_name;
SELECT table_schema,table_name FROM information_schema.tables WHERE table_schema IN ('auth_schema','user_schema','wallet_schema','payment_schema','transaction_schema','notification_schema') ORDER BY table_schema,table_name;
SELECT schemaname,tablename,indexname FROM pg_indexes WHERE schemaname IN ('auth_schema','user_schema','wallet_schema','payment_schema','transaction_schema','notification_schema') ORDER BY schemaname,tablename,indexname;

 SELECT table_schema,table_name,privilege_type FROM information_schema.role_table_grants
 WHERE grantee=current_user ORDER BY table_schema,table_name;
 SELECT sequence_schema,sequence_name FROM information_schema.sequences WHERE sequence_schema LIKE '%_schema';
 SELECT version,description,success FROM auth_schema.flyway_schema_history ORDER BY installed_rank;
 