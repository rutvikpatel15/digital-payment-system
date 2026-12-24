# PostgreSQL 18 Query Tool
 
 Use postgres on localhost port 5435. File 01 returns CREATE DATABASE commands for missing names only. Run each returned statement separately in autocommit. Select digital_payment_db, run 02 then 03 as administrator, and repeat in digital_payment_test_db. Use setup-local.bat for password initialization and Flyway. Existing schema notices are informational.
 
 Use 04 only on the main database after DemoSeed. File 05 is read-only verification. File 06-performance-queries.sql is for the test database and rolls back temporary data. Use 07 in the main database for business reports. Never manually apply the service migrations to the local database.
 
The login roles run Flyway and have CONNECT and CREATE in their respective project databases because the original V1 migration issues CREATE SCHEMA. They receive USAGE and CREATE on project schemas. They do not need superuser, role administration or cluster-wide database creation privileges. Separate runtime and migration identities before broader deployment.
