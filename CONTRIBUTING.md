# Contributing

Use JDK 21 and Maven 3.9.x. Configure the dedicated PostgreSQL test database through [local setup](LOCAL_SETUP.md). Stop the local application before a clean Windows build because the JVM holds the executable JAR open.

1. In `backend/`, run `mvnw.cmd clean verify` with the test profile and database variables loaded.
2. In `frontend/`, run `npm run lint`, `npm run test` and `npm run build`. The lint script runs TypeScript without emitting files.
3. Include regression tests for changed rules. Use a new Flyway migration for schema changes.
4. Review the Git dry run for secrets and generated files. Use only synthetic accounts and screenshots.

See [security guidance](SECURITY.md) and [test evidence](TEST_REPORT.md).
