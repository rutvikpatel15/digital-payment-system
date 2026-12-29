# Coding standards

Use these conventions for changed code. Keep formatting consistent with neighboring files and [.editorconfig](../.editorconfig). Avoid unrelated reformatting.

## Java and service boundaries

- Target Java 21 and the existing Spring Boot 3.5.16 Maven parent. Place service dependencies in the owning POM. Keep the standalone SDK build separate.
- Prefer immutable records for value data, enums for finite states, meaningful names and constructor injection. Isolate policy decisions from JDBC and transport. Introduce an interface when multiple behaviors or a real boundary justify it.
- Keep HTTP binding in controllers, authorization and transaction coordination at the service boundary, and query details in repositories. Preserve Spring proxy boundaries. See [actual responsibilities](LOW_LEVEL_DESIGN.md).
- Preserve existing response fields and status codes. Use resource nouns, consistent plural paths under /api/v1, explicit pagination and validated input. Update OpenAPI, Postman and SDK contracts together. Review changes to correlation and idempotency headers separately.
- Use existing exception mapping for validation, missing records and conflicts. Distinguish expected policy declines from runtime failures. Propagate unexpected posting errors for rollback. Preserve interruption and close owned resources.
- Log operation type, outcome and correlation context. Exclude credentials, raw payloads, personal data and signed headers.

## Money and persistence

- Construct BigDecimal from decimal text or exact values. Use compareTo for numeric equality. Reject unsupported scale instead of silently rounding. Validate positive amounts and numeric(19,2) bounds.
- Parameterize SQL, verify affected row counts and maintain consistent lock ordering. Keep both balance projections, signed journal pairs and required outbox writes in the transaction. Keep network calls outside row locks.
- Treat applied Flyway files as immutable. Add a versioned migration in the correct module and test against a new isolated database. Explain existing-data compatibility, lock duration and recovery strategy. Validate new indexes against query plans.
- Retain entry history when reversing transfers. Test duplicate and conflicting intents separately. See [concurrency](CONCURRENCY.md).

## SDK and web client

- Keep Java client APIs source compatible. Preserve JSON mappings, timeout behavior and safe retry scope. Avoid Spring dependencies in the SDK. Use loopback examples and close clients.
- Use typed React props and explicit loading, empty, error and success states. Keep tokens out of persistent browser storage. Disable duplicate submissions while pending. Label inputs, retain focus and provide keyboard paths.
- Use the existing npm lockfile and Vitest setup. Avoid adding packages for functionality already available.

## Tests and documentation

Use JUnit 5 for policies, Spring integration tests for transactional behavior and Vitest for user actions. Give each fixture independent synthetic identities. Coordinate races with barriers, latches and bounded waits. Assert final persisted outcomes, including failures and replays. Avoid sleeps, test-order dependencies and coverage exclusions. Run [isolated verification](../CONTRIBUTING.md#verify-the-change).

Document actual commands, platform limitations and units. Keep examples free of personal paths. Use relative links, accessible image text and rendered Mermaid diagrams. Label estimates separately from measured results.
