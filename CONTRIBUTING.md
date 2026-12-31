# Contributing to Digital Payment System

Welcome! You can improve a confusing setup step, add a regression test, make the payment form easier to use or investigate a slow query. Start with the [task list](docs/CONTRIBUTOR_TASKS.md) and [community expectations](CODE_OF_CONDUCT.md). Please discuss changes to money movement, schemas and public contracts before implementing them.

## Choose a first contribution

Try T14 in the [task list](docs/CONTRIBUTOR_TASKS.md). From your fork, create a branch with `git switch -c test/keep-checkout`. Run `npm.cmd --prefix frontend ci`, then `npm.cmd --prefix frontend run test -- src/Dashboard.test.tsx`. Find the retirement confirmation test and cover the choice to keep the payment instead. Assert no deletion and no submission. Repeat the focused command, run `.\verify-before-ci.bat` and include the results in your PR. A suitable commit subject is `test(frontend): preserve checkout when retirement is cancelled`. Leave manual workflow dispatch to maintainers.

## Prepare a fork

Fork the repository on GitHub. In PowerShell replace YOUR-LOGIN with your GitHub username. Keep upstream for fetching changes and origin for your fork.

~~~powershell
git clone https://github.com/YOUR-LOGIN/digital-payment-system.git
cd digital-payment-system
git remote add upstream https://github.com/rutvikpatel15/digital-payment-system.git
git fetch upstream
git switch -c test/refund-after-full upstream/main
~~~

Use short branches such as `fix/receipt-status`, `docs/linux-setup` or `feat/sdk-example`. Keep one concern per branch.

## Build and run

Use Git, JDK 21, Maven 3.9.x, PostgreSQL 18 server tools, Node.js 24 and npm. Windows PowerShell 5.1 is the verified launcher environment. Set JAVA_HOME to the JDK. See [installation](docs/INSTALLATION.md) for Linux and macOS caveats. The default local path requires no Docker, Redis or Kafka.

~~~powershell
.\check-prerequisites.bat
npm.cmd --prefix frontend ci
mvn.cmd -f backend/pom.xml package -DskipTests
mvn.cmd -f payment-sdk-java/pom.xml package -DskipTests
.\start-demo.bat
~~~

Use the printed URL and disposable credentials. Stop via `.\stop-demo.bat` from another terminal in the checkout before rebuilding. A JVM can lock its JAR on Windows. The [demo](docs/DEMO_GUIDE.md) generates its own settings. For persistent development read [configuration](docs/CONFIGURATION.md) first. Never reuse a shared or personal application database for tests.

## Verify the change

Run **.\verify-before-ci.bat** for the full [local gate](docs/CI_CD.md), including uncommitted edits. No push or pull request starts these workflows. Only a maintainer should request a hosted run after verification. The commands below are individual checks.

The package commands above only build artifacts. Run the following from the repository root for code changes.

~~~powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
npm.cmd --prefix frontend run lint
npm.cmd --prefix frontend run test
npm.cmd --prefix frontend run build
git diff --check
git status --short
~~~

The isolated workflow starts temporary PostgreSQL, runs migrations and verifies backend and SDK modules. Check the exit status and shutdown output. For documentation changes check links, examples and rendered diagrams. Report skipped checks and why. See [testing](docs/TESTING.md) and [maintainer checks](docs/MAINTAINER_GUIDE.md).

## Submit and review

1. Follow the [coding standards](docs/CODING_STANDARDS.md). Add regression tests for changed rules and new Flyway migrations for schema changes. Verify original and replayed balances, balanced entries, refund limits and rollback. Use synthetic data and local receivers only.
2. Update API examples, OpenAPI, Postman, SDK docs and changelog where behavior changes. Use sanitized screenshots for visible changes.
3. Stage specific paths and inspect `git diff --cached`. Exclude credentials, logs, generated reports and local settings. Use Conventional Commits such as `test(payment): reject new refund after full reversal`. Use a breaking-change marker and explain migration impact when applicable.
4. Push your branch to your fork and open a pull request against upstream main. Complete the [template](.github/PULL_REQUEST_TEMPLATE.md), link the issue if any and include reproducible checks.
5. Respond to review comments with evidence. Add focused follow-up commits, rerun affected checks and explain any remaining disagreements. Maintainers may request a narrower scope, tests or compatibility changes before merging.

## Report problems and suggest features

Search [issues](https://github.com/rutvikpatel15/digital-payment-system/issues) for duplicates. Use the bug form with minimal reproduction steps or the feature form with the use case, alternatives and compatibility impact. For configuration help start with [support](SUPPORT.md). Follow [private disclosure instructions](SECURITY.md) for security concerns. Never include sensitive details in a public ticket.

## Release-sensitive changes

For SDK changes, review [compatibility](docs/VERSIONING.md) and run the [packaged consumer rehearsal](docs/RELEASE.md). Record any changes to public signatures, required HTTP fields, retry rules or supported Java versions. Attach sanitized test counts and hashes to the review. Keep binaries, environment files, tokens and signing material outside Git.
