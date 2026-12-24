-- Connect pgAdmin Query Tool to the existing postgres maintenance database.
-- PostgreSQL CREATE DATABASE cannot run in a transaction or use IF NOT EXISTS.
-- Run each statement only after checking that the database does not exist.
SELECT datname FROM pg_database WHERE datname IN ('digital_payment_db','digital_payment_test_db');
SELECT 'CREATE DATABASE digital_payment_db;' AS execute_separately WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname='digital_payment_db');
SELECT 'CREATE DATABASE digital_payment_test_db;' AS execute_separately WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname='digital_payment_test_db');
