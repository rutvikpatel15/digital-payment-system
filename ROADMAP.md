# Roadmap

This is a prioritization guide. Items beyond the completed section are proposals without committed delivery dates. Review [contributor tasks](docs/CONTRIBUTOR_TASKS.md) before starting.

## Completed

- Local simulated wallet, asynchronous checkout, cancellation, reversals, disputes, double-entry posting and reconciliation.
- Database queues, signed outbound webhook delivery, retry history and lease recovery.
- Java SDK snapshot, React dashboard, disposable Windows demo, isolated regression verification and bounded benchmark runner.
- [Architecture walkthrough](docs/HIGH_LEVEL_DESIGN.md), [decision records](docs/adr/README.md) and [measured results](docs/BENCHMARK_RESULTS.md).

- Wallet-scoped tracked payment recovery, customer refund history and confirmed beneficiary removal.

## Current priorities

- Assess remaining JVM advisory matches and finish the third-party redistribution review.
- Design a safe discard policy for unsubmitted checkouts and broader recovery for direct transfers.

- Review [release blockers](docs/RELEASE_CHECKLIST.md), including tooling advisories, namespace verification, notices and cross-host reproducibility.

- Monitor repeatability of the new UUID-order and refund-eligibility tests alongside the races.
- Validate contributor workflows on GitHub after the community files reach the default branch. Confirm private reporting and manually verify the SDK workflow on GitHub.

## Short term

- Verify setup independently on Linux and macOS. Extend SDK examples for uncertain payment outcomes.
- Extend keyboard and screen reader testing across devices. Test refund history across browsers and monitor deferred chart costs.
- Demonstrate receiver deduplication across restarts and define retention for delivery and attempt history.

## Medium term

- Introduce typed local API responses incrementally with serialized contract checks.
- Exercise gateway-to-service authentication, ownership and recovery across processes.
- Compare skewed wallet demand with independent pairs and collect longer repeatable benchmark samples.

## Long-term options

Evaluate multi-host worker recovery, replica consistency, partitioning and failure drills using [scaling trade-offs](docs/SCALABILITY.md). Require evidence before adopting infrastructure. The [capacity model](docs/CAPACITY_ESTIMATION.md) is hypothetical.

## Help wanted

First contributions can verify a setup step, add a focused test or improve an accessible label. Discuss new infrastructure and public contract changes before investing in implementation. See [how to contribute](CONTRIBUTING.md).

## Checkout follow-up

Explicit retirement of unsubmitted checkouts and Edge restart, competing-tab and local webhook checks are implemented. Remaining work includes cross-engine browser automation, natural token expiry checks, durable merchant retry examples and independent Linux and macOS setup runs. See [contributor tasks](docs/CONTRIBUTOR_TASKS.md).
