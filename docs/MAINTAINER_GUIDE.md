# Maintainer guide

## Triage and community support

1. Look for secrets or real data first. Limit further exposure, ask for rotation privately and follow [security guidance](../SECURITY.md). Do not quote sensitive content.
2. Confirm the module, commit, operating system, expected behavior and smallest synthetic reproduction. Separate optional distributed reports from the local API. Link duplicates to a canonical issue.
3. Prioritize unexplained deductions, unbalanced entries, authorization and data loss. Handle suspected vulnerabilities privately. Distinguish blocked setup, confirmed defects and enhancements.
4. Offer one concrete next step. Add [labels](GITHUB_LABELS.md) only when available. Reserve beginner tasks for work with reproducible checks. Apply the [conduct policy](../CODE_OF_CONDUCT.md) consistently.
5. Discuss scope and acceptance criteria before complex work. Document deferred debt with impact, evidence, dependencies and a revisit condition. Close resolved reports with the relevant change and verification.

## Review a pull request

- Read the linked problem, compare the diff with the stated scope and check new files. Watch for generated outputs, credentials, real identifiers, unexpected dependencies and changed workflows.
- Inspect scripts before executing untrusted contributions. Use a disposable checkout and synthetic configuration without privileged secrets. Never give unreviewed fork code access to write tokens.
- Compare endpoint methods, authorization, error fields, idempotency and serialization with [API examples](API_GUIDE.md) and existing SDK clients. Inspect changes to defaults and overloads.
- Review new migrations for fresh and existing data, index cost, lock duration and recovery. Reject edits to applied migrations. Ask for updated architecture notes when boundaries change.
- Separate blockers from optional feedback. Recheck the final diff after revisions. Record skipped checks and residual risks in the review.

### Payment and ledger checklist

- [ ] Ownership and role checks run before sensitive operations. Amounts are positive, bounded, exact and validated before persistence.
- [ ] A matching key replays the original result. A changed intent fails without a second posting. Client timeout and replay are covered.
- [ ] Competing transfers take consistent locks. Check funds and daily spend under lock. Exercise both UUID directions.
- [ ] Transfer, balance projections, equal-and-opposite entries and required outbox effects share the intended commit. An injected failure leaves no partial writes.
- [ ] Cancellation and settlement have one valid winner. A reversal is a separate operation. Cumulative refunds never exceed capture, including duplicate and concurrent requests.
- [ ] Per-wallet reconciliation and per-operation totals agree after recovery. Preserve immutable history.
- [ ] A stale worker cannot acknowledge another claim. A lost callback response cannot trigger another financial posting. Check replay identity and bounded retry.

## Verification before merge

Run the [contributor checks](../CONTRIBUTING.md#verify-the-change) from a clean environment. Compare Surefire failures, errors and skipped counts with the applicable baseline. Inspect JaCoCo XML by module and source line. The [known five variable branch outcomes](CONCURRENCY.md#reproducing-the-branch-count-variation) warrant investigation when counts move. Reject changes that hide failures through exclusions or retries. Confirm that temporary PostgreSQL shut down.

The [manual workflow](GITHUB_ACTIONS.md) includes the standalone SDK and live integrations. Pull requests do not trigger verification. Require local evidence and review before requesting a synchronized main run. For UI changes check keyboard behavior, empty states and screenshots. For benchmark claims require raw counts, hardware, warm-up, repeated runs and financial invariants. For docs validate relative paths with case sensitivity, anchors, examples and Mermaid rendering.

## Dependency review

The [Dependabot config](../.github/dependabot.yml) schedules monthly version checks with one open version PR per update block. Review security alerts independently of the monthly cadence. Inspect upstream advisories, licenses, transitive changes, Maven effective versions, lockfile churn and action permissions. Split unrelated breaking updates. Check JDBC, Flyway, Java and PostgreSQL compatibility. Review container changes separately from the local path. Never assume an automated update is safe to merge.

## Release preparation

- [ ] Agree on release scope and public compatibility policy. Review [unreleased changes](../CHANGELOG.md) against Git history. Record known limitations and upgrade or rollback steps.
- [ ] Verify the chosen commit in isolation. Check frontend assets, examples, API definitions, migrations, MIT attribution, sensitive files and package contents.
- [ ] Keep the SDK at 0.1.0-SNAPSHOT until explicit release preparation. Review source and binary compatibility, choose the SDK version independently and align POM coordinates, examples and release notes. Test local consumption from a separate Maven cache.
- [ ] Obtain explicit maintainer authorization before creating tags, publishing packages or deploying. Verify resulting artifacts and checksums before announcing availability.

## GitHub settings to review manually

After merge check the issue chooser, pull request body, owner suggestions and Dependabot logs on the default branch. Confirm private vulnerability reporting and a private conduct channel. Review workflow permissions, branch protections and required checks. A sole owner's own pull requests cannot depend on that owner's self-approval. Do not require unavailable reviewers.
