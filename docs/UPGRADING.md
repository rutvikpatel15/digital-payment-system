# Upgrade and rollback

There is no established previous stable release. These steps apply to existing development checkouts.

1. Record the current commit, dependency lockfile, SDK coordinate, configuration names and artifact hashes. Keep private values outside version control. Prepare and verify a recoverable database backup through your authorized procedure before planning data changes.
2. Compare [the changelog](../CHANGELOG.md) and migrations since your revision. Never edit applied Flyway scripts. Verify old and new readers against a disposable database before adopting schema changes.
3. Use [installation instructions](INSTALLATION.md), install the matching SDK locally and compile consumers. Rehearse using isolated accounts. Check balances, receipts, retries, webhook verification and reconciliation.
4. Before switching versions stop new writes and drain or account for outstanding jobs. Preserve payment keys and delivery identities. Avoid running incompatible workers concurrently.

If checks fail, stop the candidate and restore the previous verified application, frontend and SDK together when the schema remains compatible. Otherwise prefer a reviewed forward fix. Database recovery requires a tested restore procedure and reconciliation of intervening writes before resuming. Never reset the application database or replay uncertain payments as a routine rollback.

## Retired checkout keys

V8 adds payment_schema.retired_checkouts. Apply existing migrations in order via Flyway. Rehearse on a disposable copy with synthetic payments. Verify retirement returns 204, an old retry returns 409 and an accepted payment remains readable. Upgrade every payment writer before enabling retirement. Earlier writers do not consult retired keys, so pause payment writes before rollback and preserve the table and all retired references. Do not prune or reuse keys.
