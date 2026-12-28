# Architecture decision records

These retrospective records describe observed behavior. Alternatives are engineering comparisons, not claims about historical meetings. [Earlier design notes](../ARCHITECTURE_DECISIONS.md) cover the Phase 5 refactor.

- [001 · PostgreSQL as posting authority](001-postgresql.md)
- [002 · Double-entry posting](002-journal.md)
- [003 · Idempotent financial operations](003-idempotency.md)
- [004 · Commit intent and work together](004-outbox.md)
- [005 · Database-backed payment queue](005-queue.md)
- [006 · Order wallet locks](006-ordering.md)
- [007 · Use FOR NO KEY UPDATE](007-row-lock.md)
- [008 · Bound Java 21 virtual-thread work](008-virtual-threads.md)
- [009 · Standalone Java SDK](009-sdk.md)
- [010 · Signed callbacks and per-delivery history](010-webhooks.md)
- [011 · Separate local and distributed modes](011-deployment.md)
- [012 · Retain the default poll delay](012-polling.md)
