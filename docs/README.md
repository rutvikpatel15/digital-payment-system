# Developer documentation

Start with [your first simulated payment](../QUICK_START.md). Choose the disposable demo if you do not want to provision a persistent database.

| Task | Guide |
|---|---|
| Rehearse a release | [Release notes](RELEASE.md) · [Checklist](RELEASE_CHECKLIST.md) · [Versions](VERSIONING.md) · [Upgrading](UPGRADING.md) |
| Consume or review the SDK | [Quick start](SDK_QUICKSTART.md) · [Publishing prerequisites](SDK_PUBLISHING.md) · [Dependencies](DEPENDENCIES.md) · [Notices](THIRD_PARTY_NOTICES.md) |
| Install tools on Windows, Linux or macOS | [Installation](INSTALLATION.md) |
| Launch and stop a temporary system | [Demo guide](DEMO_GUIDE.md) |
| Keep a reusable development environment | [Local development](LOCAL_DEVELOPMENT.md) and [configuration](CONFIGURATION.md) |
| Understand endpoint behavior | [Local API](API_GUIDE.md) and [PowerShell, curl and Java examples](API_EXAMPLES.md) |
| Run the collection | [Postman](POSTMAN_GUIDE.md) |
| Consume payments in Java | [SDK](SDK_GUIDE.md) and [Spring Boot integration](SPRING_BOOT_INTEGRATION.md) |
| Receive events | [Webhooks](WEBHOOKS.md), [security](WEBHOOK_SECURITY.md) and [recovery](WEBHOOK_RECOVERY.md) |
| Diagnose problems | [Troubleshooting](TROUBLESHOOTING.md) and [FAQ](FAQ.md) |
| Change the code | [Developer guide](DEVELOPER_GUIDE.md), [architecture](ARCHITECTURE.md) and [decisions](ARCHITECTURE_DECISIONS.md) |
| Verify behavior | [Testing](TESTING.md), [strategy](TEST_STRATEGY.md), [coverage](TEST_COVERAGE.md) |
| Measure performance | [Benchmarks](PERFORMANCE.md), [results](BENCHMARK_RESULTS.md), [tuning](PERFORMANCE_TUNING.md) and [database findings](DATABASE_OPTIMIZATION.md) |

Project history is recorded in [PROGRESS.md](../PROGRESS.md) and [PROJECT_AUDIT.md](../PROJECT_AUDIT.md).


## Explore the system

- [Flow frontend](FRONTEND.md) · [Design system](DESIGN_SYSTEM.md) · [Accessibility](ACCESSIBILITY.md) · [Frontend performance](FRONTEND_PERFORMANCE.md)
- [Payment flows and database relationships](PAYMENT_FLOWS.md) · [Screen gallery](GALLERY.md)
- [Class design](LLD.md) · [Database design](DATABASE_DESIGN.md) · [Queue recovery](QUEUE_ARCHITECTURE.md) · [Concurrency](CONCURRENCY.md) · [Patterns](DESIGN_PATTERNS.md)
- [IDE configuration](IDE_SETUP.md) · [pgAdmin](PGADMIN_SETUP.md) · [API inventory](API_DOCUMENTATION.md)
- [Current verification snapshot](../README.md#testing) · Historical [test](../TEST_REPORT.md) and [performance](../PERFORMANCE_REPORT.md) reports


## System design

| Starting question | Read |
|---|---|
| Where are the boundaries and diagrams? | [High-level design](HIGH_LEVEL_DESIGN.md) and [diagram directory](HIGH_LEVEL_DESIGN.md#diagram-directory) |
| Which classes own the rules? | [Low-level design](LOW_LEVEL_DESIGN.md) and [transaction races](CONCURRENCY.md) |
| What does PostgreSQL enforce? | [Database inventory](DATABASE_DESIGN.md) |
| Which guarantees cross processes? | [Distributed systems](DISTRIBUTED_SYSTEMS.md) and [reliability](SCALABILITY.md) |
| How much traffic should we model? | [Hypothetical sizing](CAPACITY_ESTIMATION.md) |
| Why these choices? | [Decision records](adr/README.md) and [interview walkthroughs](SYSTEM_DESIGN_INTERVIEW.md) |


## Community

- [Contribute](../CONTRIBUTING.md) · [Task list](CONTRIBUTOR_TASKS.md) · [Coding standards](CODING_STANDARDS.md) · [Pull request checklist](../.github/PULL_REQUEST_TEMPLATE.md)
- [Support](../SUPPORT.md) · [Conduct](../CODE_OF_CONDUCT.md) · [Security](../SECURITY.md)
- [Maintainer guide](MAINTAINER_GUIDE.md) · [Suggested labels](GITHUB_LABELS.md) · [Readiness audit](OPEN_SOURCE_READINESS.md)
- [Roadmap](../ROADMAP.md) · [Changelog](../CHANGELOG.md)


## Manual CI

[Local verification](CI_CD.md) · [GitHub Actions](GITHUB_ACTIONS.md) · [Quality gates](QUALITY_GATES.md) · [Build troubleshooting](BUILD_TROUBLESHOOTING.md)
