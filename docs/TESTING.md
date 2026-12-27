# Phase 6 isolated verification

Use Windows PowerShell 5.1 from the repository root with Java 21, Maven, PostgreSQL 18 binaries and the existing frontend dependencies. Use a fresh shell without Spring, Flyway or database overrides. No application services need to be running.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
if ($LASTEXITCODE) { throw 'Isolated verification failed' }
npm.cmd --prefix frontend run test
if ($LASTEXITCODE) { throw 'Vitest failed' }
npm.cmd --prefix frontend run build
if ($LASTEXITCODE) { throw 'Frontend build failed' }
```

Repeat the first command for concurrency checks. Each run initializes a new cluster with generated credentials and verifies its directory and port before migrations. The runner stops the fixture and removes its database data directory. It retains logs and query plans under target/fixture-*. The SDK live tests require the fixture API. Running the client tests alone skips those checks.

Review each module's target/surefire-reports for test counts. Open target/site/jacoco/index.html or inspect jacoco.xml beside it. The aggregate uses backend/coverage-report/target/site/jacoco-aggregate. See [coverage](TEST_COVERAGE.md) and [strategy](TEST_STRATEGY.md). Warnings from controlled failures can appear in a successful run. Require zero failures, errors and skips in the complete workflow.

## Earlier developer workflows

The following local workflows can contact application databases. Keep them separate from isolated verification.
 
 Run scripts/check-resume.ps1 in Windows PowerShell to simulate missing role passwords and a subsequent rerun in an isolated directory. From backend run java scripts/SourceCheck.java with JDK 21 to parse the local Java sources and compile and exercise the PDF renderer. Neither check requires database access.
 
 Run setup-local.bat then test-local.bat. Use verify-all-local.bat when both processes are running. The wrapper checks the test database, Maven, frontend build, type checking and Vitest, then checks main database access and HTTP availability. It does not automate the browser journey. Read [test evidence](../TEST_REPORT.md) and [performance methodology](../PERFORMANCE_REPORT.md).
 
The verification script also signs in with the seeded customer or prompts for an existing local customer. It checks identity, profile, two forbidden responses, wallet reconciliation and logout. Run against the running local stack after setup. Avoid using an administrator account for this check.
