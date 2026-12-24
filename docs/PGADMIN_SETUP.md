# pgAdmin 4 and PostgreSQL 18 setup

The application connects directly to PostgreSQL at `localhost:5435` through JDBC. pgAdmin 4 is an administration UI; its web port is not a JDBC endpoint. The existing Windows service is `postgresql-x64-18`.

1. Open pgAdmin 4 from the PostgreSQL 18 Start menu group. Expand **Servers** and register or open the existing local server. In **Connection**, use host `localhost`, port `5435`, maintenance database `postgres`, and username `postgres`. Enter the existing administrator password in pgAdmin's password prompt; never paste it into chat or source.
2. Open the maintenance database's **Query Tool**. Run `SELECT current_setting('server_version'), inet_server_port();` and confirm PostgreSQL 18 and port 5435.
3. Inspect `SELECT datname FROM pg_database WHERE datname IN ('digital_payment_db','digital_payment_test_db');`. Use [01-create-database.sql](../database/01-create-database.sql) to create only missing names. Execute each `CREATE DATABASE` separately with auto-commit; PostgreSQL rejects it inside a transaction block. The automated `setup-local.bat` performs existence checks.
4. Select `digital_payment_db` in the browser tree and open its **Query Tool**. Run [02-create-schemas.sql](../database/02-create-schemas.sql), then [03-create-users-and-permissions.sql](../database/03-create-users-and-permissions.sql) as `postgres`. Repeat those two scripts in `digital_payment_test_db`. The roles receive no password from checked-in SQL. Set them privately through pgAdmin **Login/Group Roles → Properties → Definition** or let `setup-local.bat` generate passwords.
5. Run `setup-local.bat` for a complete local setup. It prompts for the existing administrator password with hidden input, creates only missing project databases, builds the local backend, and starts it briefly. Flyway then creates application tables from `backend/local-backend/src/main/resources/db/migration/V1__local_schema.sql`. Do not manually execute that migration in Query Tool before Flyway.
6. In pgAdmin, right-click **Databases** and **Refresh**. Expand `digital_payment_db → Schemas`, then each of auth_schema, user_schema, wallet_schema, payment_schema, transaction_schema, notification_schema. Expand **Tables**; right-click a table and choose **View/Edit Data → All Rows** to inspect inserted records.
7. Open [05-verification-queries.sql](../database/05-verification-queries.sql) in the `digital_payment_db` Query Tool to inspect tables and indexes. In **Properties → Constraints** and **Indexes**, inspect primary, foreign, unique, check, and index definitions. [06-sample-business-queries.sql](../database/06-sample-business-queries.sql) contains read-only business queries. Use it to inspect wallet balances, transfers, payments, and balanced ledger operations.
8. [04-seed-data.sql](../database/04-seed-data.sql) explains the seed boundary. Demo passwords are hashed by the application, never inserted as plaintext by pgAdmin. Local demo seeding is enabled by `LOCAL_DEMO_SEED=true` in the ignored `.env`.

If connection fails, confirm the PostgreSQL Windows service is running, run `Test-NetConnection localhost -Port 5435`, check the registered pgAdmin server port, and verify the existing administrator password locally. Do not reset an unrelated PostgreSQL installation. Tests use `digital_payment_test_db` with a separate role; never point automated tests at `digital_payment_db`.

## Inspect the active database

Payment used the installed PostgreSQL 18.4 service on port 5435.

Open [verify-local.sql](../database/verify-local.sql) in the Query Tool for digital_payment_db or digital_payment_test_db after Flyway has run. The read-only transaction returns role privileges, table names, indexes, migration states, queue counts and consistency checks. Expected object counts are in [Database design](DATABASE_DESIGN.md).
