# Contributor tasks

These are scoped proposals, not published issues or assignments. Search for related work before starting. For larger changes, discuss the contract and test design first. See [contribution steps](../CONTRIBUTING.md), [label suggestions](GITHUB_LABELS.md) and [branch evidence](CONCURRENCY.md#reproducing-the-branch-count-variation).

### Open work by difficulty

| Level | Available tasks |
| --- | --- |
| Beginner | T14 checkout cancellation test, T3 Linux and T4 macOS setup verification |
| Intermediate | T8 delivery retention, T11 merchant recovery across a client restart |
| Advanced | T7 durable deduplication, T9 typed payment response, T12 contention benchmarks, T13 distributed recovery |

T1, T2, T5, T6 and T10 are completed references. Choose one open item and include reproduction evidence in your pull request.

## T1. Exercise both wallet UUID orderings (implemented locally in Phase 12)

**Intermediate** · Suggested labels testing, backend

Random wallet IDs can leave all four ordering branches in [WalletService](../backend/services/wallet-service/src/main/java/com/rutvik/payment/wallet/service/WalletService.java) one-sided. Extend [transfer tests](../backend/services/wallet-service/src/test/java/com/rutvik/payment/wallet/ConcurrentTransferIntegrationTest.java).

- **Acceptance** — Fund two wallets, sort their actual IDs and exercise both directions explicitly. Verify source and destination using unequal amounts and check net-zero journals.
- **Verification** — Run isolated verification twice and compare lines 30, 31, 34 and 35. Keep the overspend race.
- **Dependencies** — JDK 21, PostgreSQL 18 fixture

## T2. Separate refund eligibility from race order (implemented locally in Phase 12)

**Introductory** · Suggested labels good first issue, testing

[PostingIntegrationTest](../backend/local-backend/src/test/java/com/rutvik/payment/local/PostingIntegrationTest.java) permits either legal race winner. The [eligibility guard](../backend/local-backend/src/main/java/com/rutvik/payment/local/PaymentProcessing.java#L94) can go untested.

- **Acceptance** — Exercise a permitted partial, reverse the remainder, replay the original key successfully and reject a new partial against the fully refunded payment. Assert unchanged rows and balances after rejection.
- **Verification** — Run sequential cases and the original concurrent suite on the isolated fixture.
- **Dependencies** — JDK 21, local integration fixture

## T3. Verify Linux onboarding

**Introductory** · Suggested labels documentation, help wanted

[Installation](INSTALLATION.md) marks Linux unverified. Check it against [frontend configuration](../frontend/vite.config.ts).

- **Acceptance** — Record distribution, tool versions and corrected commands for the tested path. Identify any Windows-only limitations.
- **Verification** — Use a fresh checkout and disposable data. Verify health, login, shutdown and cleanup. Report skipped stages.
- **Dependencies** — Linux host, JDK, Maven, PostgreSQL 18, Node

## T4. Verify macOS onboarding

**Introductory** · Suggested labels documentation, help wanted

The [macOS steps](INSTALLATION.md) assume tool locations that may vary by architecture.

- **Acceptance** — Document tested tool discovery, architecture and any unsupported setup steps. Never commit machine paths.
- **Verification** — Verify tool versions, builds, startup and cleanup using a disposable environment. Distinguish observed results from assumptions.
- **Dependencies** — macOS and documented prerequisites

## T5. Make partial refunds keyboard friendly (implemented locally in Phase 13)

**Intermediate** · Suggested labels frontend, accessibility

The [refund form](../frontend/src/History.tsx) replaced the prompt. Vitest checks focus, cancel, invalid values, blank remaining amount and double activation. Edge submitted a partial amount with Enter. See [keyboard checks](ACCESSIBILITY.md).

- **Acceptance** — Expose an accessible name, cancel path, validation feedback and focus restoration. Cancel must send zero requests. Blank must still mean remaining balance.
- **Verification** — Extend [dashboard tests](../frontend/src/Dashboard.test.tsx) for keyboard submission, cancellation, invalid input and double activation.
- **Dependencies** — React, Vitest and manual keyboard check

## T6. Measure deferred dashboard charts (implemented locally in Phase 13)

**Intermediate** · Suggested labels frontend, performance

The [workspace](../frontend/src/Workspace.tsx) now loads activity charts on demand. See the [paired build comparison](FRONTEND_PERFORMANCE.md) for initial and deferred bytes.

- **Acceptance** — Compare lazy chart loading with the current entry. Preserve loading and error states. Document measured initial and subsequent bytes. Avoid raising warning limits.
- **Verification** — Run Vitest and production builds on the same lockfile. Check login and chart rendering with an empty browser cache.
- **Dependencies** — Node 24, npm, browser

## T7. Demonstrate durable webhook deduplication

**Advanced** · Suggested labels sdk, webhooks, database

[LocalWebhookReceiver](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/LocalWebhookReceiver.java) deduplicates in memory. Restart loses that state.

- **Acceptance** — Add a separate example using a durable event ID and atomic consumer effect. Keep signature checks before persistence and keep Spring out of the SDK.
- **Verification** — Deliver a signed fixture twice across receiver restart and simulate a lost acknowledgement. Assert one committed effect. Reject an invalid signature.
- **Dependencies** — Loopback receiver, isolated storage and design review

## T8. Define delivery history retention

**Intermediate** · Suggested labels webhooks, documentation

[Webhook storage](../backend/local-backend/src/main/resources/db/migration/V6__webhook_outbox.sql) and [history queries](../backend/local-backend/src/main/java/com/rutvik/payment/local/webhook/WebhookSubscriptions.java) need an explicit retention design beyond subscription deletion.

- **Acceptance** — Propose retention by state including retries, dead letters, audit needs and event identity. Exclude active leases. Document recovery and rollback. No automatic purge in this task.
- **Verification** — Walk through synthetic active, expired and replayed examples with expected retained rows.
- **Dependencies** — Maintainer review and schema knowledge

## T9. Type one local payment response

**Advanced** · Suggested labels backend, testing

The local [wallet facade](../backend/local-backend/src/main/java/com/rutvik/payment/local/WalletService.java) returns JDBC maps. A column alias change can silently change [HTTP output](../backend/local-backend/src/main/java/com/rutvik/payment/local/WalletController.java).

- **Acceptance** — Introduce a typed boundary for one payment lookup after agreeing on JSON fixtures. Preserve field names, nullability, status and decimal representation.
- **Verification** — Compare serialized responses before and after. Run OpenAPI checks, live SDK tests and Vitest.
- **Dependencies** — Jackson, isolated PostgreSQL and compatibility review

## T10. Cover standalone SDK in CI (implemented locally in Phase 12)

**Intermediate** · Suggested labels sdk, testing

The [workflow](../.github/workflows/ci.yml) runs backend and frontend jobs. The [SDK POM](../payment-sdk-java/pom.xml) is independent.

- **Acceptance** — Propose a Java 21 SDK job with read-only permissions. Report unit and live checks separately. Never count missing fixture checks as passed.
- **Verification** — Run the SDK unit selection locally. Compare with [isolated verification](../scripts/verify-isolated.ps1) and inspect skipped tests. Validate workflow syntax.
- **Dependencies** — Maven, Java 21 and CI review

## T11. Explain ambiguous checkout completion

**Intermediate** · Suggested labels sdk, documentation

[CheckoutExample](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/CheckoutExample.java) demonstrates a matching replay. Consumers also need guidance for persisting order identity across a timeout and a fresh client.

- **Acceptance** — Add a runnable example that reuses an existing intent and key, bounds lookup and returns an explicit unknown outcome at deadline.
- **Verification** — Simulate lost response on loopback, rebuild the client and assert one payment ID and one deduction. Check transport failure cleanup.
- **Dependencies** — Java 21 SDK and local test receiver

## T12. Compare hot and independent wallet pairs

**Advanced** · Suggested labels performance, database

The [published comparison](BENCHMARK_RESULTS.md) uses two wallets. Separate lock contention from endpoint capacity in [PaymentBenchmark](../performance-tests/java/com/rutvik/payment/local/PaymentBenchmark.java).

- **Acceptance** — Compare independently funded pairs with the shared pair at equal request counts. Report acceptance, settlement, queue age and reconciliation separately.
- **Verification** — Use only opt-in isolated runs with 1, 5 or 10 clients. Repeat each case and check balances, duplicate effects and ledger totals.
- **Dependencies** — Isolated benchmark tooling and sufficient temporary disk

## T13. Verify distributed payment recovery

**Advanced** · Suggested labels testing, backend, help wanted

[Service boundaries](DISTRIBUTED_SYSTEMS.md) leave uncertainty if a wallet commits before an HTTP response is lost.

- **Acceptance** — Design an opt-in local gateway-to-service fixture and define the expected state after timeout. Include ownership checks. Preserve the default local path.
- **Verification** — Inject a controlled response loss, inspect durable state and report duplicate effects explicitly. Use synthetic isolated stores and no external endpoints.
- **Dependencies** — Service contract review and isolated process lifecycle

## T14. Test choosing Keep checkout

**Beginner** · Suggested labels good first issue, frontend, testing

[Workspace](../frontend/src/Workspace.tsx) asks before retiring a preparation. The [dashboard tests](../frontend/src/Dashboard.test.tsx) cover confirmation but leave the cancellation branch untested.

- **Acceptance** — With a prepared checkout, choose Keep checkout. Verify the dialog closes, Recover payment is still available, no DELETE occurs and no payment is submitted.
- **Verification** — Use the existing prepared fixture, run the focused Vitest file and the complete frontend suite. Check both Enter and pointer activation where supported.
- **Dependencies** — Node 24 and the existing frontend lockfile. No live API required.
