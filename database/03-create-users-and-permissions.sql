-- Guard against selecting an unrelated database before any role changes.
DO $$ BEGIN IF current_database() NOT IN ('digital_payment_db','digital_payment_test_db') THEN RAISE EXCEPTION 'Wrong database'; END IF; END $$;
-- Run as postgres in digital_payment_db, then again in digital_payment_test_db, after script 02.
-- Roles have no password until setup-local.ps1 or pgAdmin sets one privately.
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='payment_app') THEN CREATE ROLE payment_app LOGIN; END IF; END $$;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='payment_test') THEN CREATE ROLE payment_test LOGIN; END IF; END $$;
GRANT CONNECT, CREATE ON DATABASE digital_payment_db TO payment_app;
GRANT CONNECT, CREATE ON DATABASE digital_payment_test_db TO payment_test;
DO $$
DECLARE selected_role text;
BEGIN
  IF current_database()='digital_payment_db' THEN selected_role:='payment_app';
  ELSIF current_database()='digital_payment_test_db' THEN selected_role:='payment_test';
  ELSE RAISE EXCEPTION 'Select digital_payment_db or digital_payment_test_db in pgAdmin Query Tool'; END IF;
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA auth_schema TO %I',selected_role);
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA user_schema TO %I',selected_role);
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA wallet_schema TO %I',selected_role);
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA payment_schema TO %I',selected_role);
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA transaction_schema TO %I',selected_role);
  EXECUTE format('GRANT USAGE, CREATE ON SCHEMA notification_schema TO %I',selected_role);
END $$;
