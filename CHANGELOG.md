# Changelog

## Unreleased

### Checkout safety and onboarding

- Added explicit retirement of prepared checkouts, with V8 retired keys protecting against delayed payment submissions. Accepted payments cannot be retired.
- Extended the packaged Java checkout example with paginated refund checks and reconciliation. Documented the Windows demo, first contribution and dependency review.

### Security maintenance and reliability

- Updated the Vitest and jsdom tooling, removed unused react-hook-form and refreshed managed JVM dependencies. See [the advisory review](docs/DEPENDENCIES.md).
- Added wallet-scoped checkout recovery using Flyway V7, paginated customer refunds with exact totals, Java SDK refund queries and owner-only beneficiary deletion.
- Expanded multi-tab, queue interruption, authorization, customer, administrative and webhook regression checks.

The local [release rehearsal](docs/RELEASE.md) adds SDK sources and Javadoc, isolated Maven consumer verification, portable static assets, a manifest and SHA-256 checksums. These artifacts are unpublished. The SDK remains 0.1.0-SNAPSHOT. Earlier local verification notes did not establish tagged releases.

### Flow frontend

- Added responsive navigation, a persistent theme, a reviewed payment flow and webhook controls. Refund confirmation now supports keyboard input. Charts and authenticated routes load separately.
- Added Vitest V8 coverage and [browser evidence](docs/GALLERY.md).

### Added

- Initial simulator, frontend, service modules, gateway, ledger and operational examples (981d0c1).
- Transactional webhook delivery, retry history and lease recovery (057a2f9).
- Standalone Java SDK with signature verification (31a710c), checkout and Spring consumer examples (6c5fdf5).
- Isolated demo and developer menu (32ab20d).

### Changed

- Separated payment posting and ledger safety from the local facade and added request correlation (89b64c1).

### Fixed

- Required a transfer identity for capture and refund (51f9563).
- Preserved interruption during distributed outbox publication (763b33b).
- Corrected the PostgreSQL foreign-key lock conflict observed under concurrent posting (139c72f).

### Testing

- Added isolated wallet locking, rollback and service tests (0329397, ba0f673) and frontend regression coverage (c7cf140).
- Recorded UUID ordering and refund race coverage variation (ba6b9de). See [test evidence](PROGRESS.md).

### Performance

- Added bounded isolated workloads and CSV, JSON and HTML reporting (ede8caf, 5aec09e). Documented the polling trade-off (cd8be0a).

### Documentation

- Expanded OpenAPI, Postman and onboarding material (8d1ab87, 9172394).
- Added screenshots, system diagrams, a revised README and verification results (4525894 through cda68f2).
- Added migration inventory, design guides, capacity estimates, decision records and interview preparation (2fd1d7b through ce0749b).

Earlier local test reports, including PDF, CSV, refund and dispute checks, remain in [test records](TEST_REPORT.md) and [the audit](PROJECT_AUDIT.md).
