# Make a change

1. Follow [Quick start](../QUICK_START.md), then read the [architecture](ARCHITECTURE.md). Use synthetic data. Keep the local JDBC backend separate from the distributed services and gateway.
2. Open backend/pom.xml in a Java 21 IDE. Open payment-sdk-java/pom.xml separately for client work and frontend for React. The SDK has no Spring dependency. Local mode does not require Kafka or Redis.
3. Work on a branch. Keep money checks, authorization, transaction boundaries, ordered wallet locks and idempotency behavior under test. Add new numbered Flyway migrations instead of editing applied ones.
4. If an operation changes, update the local controllers, [examples](../backend/local-backend/src/main/resources/api-examples.json), [Postman collection](../postman/collection.json) and SDK contracts together. The documentation customizer uses the HTTP method and full path as the lookup key.
5. Run [isolated verification](TESTING.md), the [example smoke](DEMO_GUIDE.md), frontend tests and the production build. Use the [bounded benchmark](PERFORMANCE.md) for performance changes.
6. Review git status and git diff --check. Never include .env, credentials, target, node_modules, logs, database files or generated receipts. Include the actual commands and results in your pull request. See [contribution guidance](../CONTRIBUTING.md) and [security](../SECURITY.md).

The developer menu is interactive or accepts a numeric choice, for example `.\developer-menu.bat -Choice 10` for Vitest. Persistent provisioning is option 2. Options 3 and 4 build without starting the system. Options 5–7 manage the persistent stack. Option 8 is the full isolated Java verification. Option 9 runs the standalone SDK suite. Option 11 runs the small baseline. Option 12 uses temporary ports. Options 13–15 refer to persistent URLs and status. Choose 16 to exit.
