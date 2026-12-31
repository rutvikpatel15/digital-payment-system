# Release checklist

## Rehearsal evidence

- [x] Preserve manual-only verification and read-only release workflow permissions.
- [x] Verify Java 21, Maven, Node 24, PostgreSQL 18 and the complete regression baseline.
- [x] Inspect SDK binary, sources, API documentation, POM and runtime dependencies.
- [x] Confirm packaged checkout, duplicate replay, partial and remaining refunds, Spring wiring and signed receiver tests.
- [x] Validate the frontend archive, manifest and SHA-256 evidence. Confirm disposable database and consumer cleanup.

## Before any publication

- [ ] Review high and critical [tooling findings](DEPENDENCIES.md), run a current JVM vulnerability scan and prepare dependency notices. Block distribution pending resolution or documented maintainer assessment.
- [ ] Decide whether to persist uncertain payment intents and expose cumulative customer refund data. Add authorized admin and local webhook browser coverage or explicitly scope the limitations in the release notes.
- [ ] Confirm public coordinates and release versions, run API compatibility review, validate deprecations and review [SDK publishing](SDK_PUBLISHING.md).
- [ ] Rebuild from a clean, synchronized, reviewed SHA. Verify [upgrade and rollback](UPGRADING.md), artifact contents and checksums on a second host. Review archived profile defaults and ensure no private overrides.
- [ ] Obtain separate explicit approval for any signing, tagging, release, deployment or publication. This checklist does not authorize those operations.
