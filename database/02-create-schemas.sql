DO $$ BEGIN IF current_database() NOT IN ('digital_payment_db','digital_payment_test_db') THEN RAISE EXCEPTION 'Wrong database'; END IF; END $$;
-- Connect to digital_payment_db; repeat against digital_payment_test_db. Flyway owns all table DDL.
CREATE SCHEMA IF NOT EXISTS auth_schema;
CREATE SCHEMA IF NOT EXISTS user_schema;
CREATE SCHEMA IF NOT EXISTS wallet_schema;
CREATE SCHEMA IF NOT EXISTS payment_schema;
CREATE SCHEMA IF NOT EXISTS transaction_schema;
CREATE SCHEMA IF NOT EXISTS notification_schema;
