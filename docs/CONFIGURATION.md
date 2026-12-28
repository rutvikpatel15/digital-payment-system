# Local configuration

[.env.example](../.env.example) is a reference. Windows persistent setup creates an ignored root .env only when absent. It refuses incomplete secrets. Do not paste tokens into the example or commit local environment files. The demo creates its own process environment. Spring Boot does not automatically load the root .env when running Java directly.

| Setting | Meaning |
|---|---|
| DB_HOST, DB_PORT | Persistent scripts expect localhost and 5435 |
| DB_NAME, DB_USERNAME, DB_PASSWORD | digital_payment_db, payment_app, private role password |
| TEST_DB_NAME, TEST_DB_USERNAME, TEST_DB_PASSWORD | digital_payment_test_db, payment_test, separate private password |
| SPRING_PROFILES_ACTIVE | local for persistent mode. The isolation runner owns test mode |
| SERVER_PORT, LOCAL_CORS_ORIGIN | Windows launchers set 8181 and http://localhost:5181 |
| VITE_API_BASE_URL, VITE_MODE | Backend origin without /api/v1 and local mode. Browser-visible values only |
| JWT_SECRET | Independent random signing material of at least 32 UTF-8 bytes |
| LOCAL_DEMO_SEED, DEMO_PASSWORD, ADMIN_PASSWORD | Optional local identities. Seed passwords need at least 12 characters |
| WEBHOOK_MASTER_KEY, WEBHOOK_DESTINATIONS | Separate 32-byte minimum master key and exact comma-separated allowlist. Leave destinations empty to disable enrollment |
| WEBHOOK_TEST_LOOPBACK | Restricted to test fixtures. Never enable for persistent operation |
| JOBS_WORKERS, JOBS_BATCH, LOCAL_OUTBOX_POLL_MS | Internal worker count, batch and delay. Defaults 2, 12 and 1500 ms |
| WEBHOOKS_WORKERS, WEBHOOKS_ATTEMPTS, WEBHOOKS_POLL | Delivery workers, attempt limit and polling delay. Defaults 2, 6 and 1000 ms |
| LOGGING_LEVEL_ROOT | Root log level, WARN by default. Inspect logs locally and redact secrets |
| POSTGRES_PASSWORD, GRAFANA_ADMIN_PASSWORD | Optional infrastructure settings outside the standard local path |

Frontend port 5181 is set by Vite and the npm development command. Use the exact hostname shown by the launcher. For a manual change set the backend environment, VITE_API_BASE_URL, CORS origin and Vite CLI port together. The standard batch launchers keep the published ports fixed.

For manual setup generate a distinct value per secret with a password manager or `openssl rand -hex 32` in a private shell. Existing database role passwords must match PostgreSQL. Changing the JWT secret invalidates tokens. Coordinate webhook master-key rotation with receivers. See [webhook policy](WEBHOOK_SECURITY.md).
