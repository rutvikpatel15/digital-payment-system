# Release rehearsal and draft release notes

**Unpublished.** Application 1.0.0 is the proposed first stable release of the simulator. The independent SDK candidate under consideration is 0.1.0-rc.1. Current artifacts use the actual SDK 0.1.0-SNAPSHOT version. No tag, package or GitHub release exists as a result of this procedure.

## Rehearse on Windows

Use a clean configuration without frontend environment overrides, JDK 21, Maven 3.9.x, PostgreSQL 18 binaries, Node 24 and Windows PowerShell 5.1. Allow Maven and npm registry access. The empty consumer cache needs dependency downloads. Do not run against the application database.

```powershell
.\verify-before-ci.bat
if ($LASTEXITCODE) { throw 'Local verification failed' }
npm.cmd --prefix frontend run coverage
if ($LASTEXITCODE) { throw 'Frontend coverage failed' }
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\release-check.ps1
if ($LASTEXITCODE) { throw 'Rehearsal failed' }
```

The [rehearsal](../scripts/release-check.ps1) expects the successful local summary. Repeat all commands after changing the build or configuration. It compares selected input timestamps and checks artifacts. These are local safety checks. Only a reviewed, clean commit can establish release provenance. The existing manual release workflow also performs Maven clean before verification. It checks the verified main SHA, retains evidence and uploads the rehearsal directory only on success. Nothing here signs, deploys or publishes.

### Output contract

The ignored target/rehearsal directory holds local-backend-1.0.0.jar, frontend.zip, payment-sdk-java-0.1.0-SNAPSHOT.jar, its -sources.jar and -javadoc.jar, the matching .pom, manifest.json and SHA256SUMS. Treat output as incomplete until a successful exit. Compare hashes using Get-FileHash with SHA256. The manifest describes six payloads. SHA256SUMS also covers the manifest. Digests verify integrity against a trusted copy and do not authenticate an author.

The script rebuilds SDK archives twice from copied main sources and checks equality. It checks the Spring Boot entry point, packaged profile files, frontend entry references, archive paths and selected secret patterns. It starts the packaged backend using disposable PostgreSQL, then exercises [the consumer fixture](../scripts/check-consumer.ps1). Maven sees the packaged POM and binary in a new local repository. The [plain test](../examples/packaged/PackagedTest.java) asserts the loaded JAR path and runs the checkout example before Spring dependencies are added. The second pass uses the [Spring example](../examples/spring/example/ConsumerCheck.java). Fixture contents are removed after verification.

## Draft notes for the simulator

- Study JWT sessions, simulated INR transfers, asynchronous payments, refunds, reconciliation and signed webhook delivery. The local Spring Boot 3.5.16 application keeps wallet posting and ledger updates transactional. The distributed modules are separate development targets.
- The Flow workspace adds payment review, keyboard refund entry and deferred charts (0b04b9d). Local coverage reporting landed in 471904d. Earlier work includes transactional webhook delivery (057a2f9) and manual SHA-checked dispatch (4517faf).
- Use [installation](INSTALLATION.md) and the [disposable demo](DEMO_GUIDE.md). Java consumers should follow the [local SDK quick start](SDK_QUICKSTART.md).
- Verification recorded 121 backend, 20 SDK and 26 React tests passing. Three Spring checks and the packaged consumer reruns are separate evidence. See [the audit](../PROJECT_AUDIT.md) for scope.
- Closing the payment dialog loses its in-memory retry key. Reconcile history before starting another submission. Customer refund history is incomplete. Administrative and webhook mutation UI tests rely on mocks. Simulated funds only.
- Review [upgrade and rollback](UPGRADING.md), [dependencies](DEPENDENCIES.md), [versioning](VERSIONING.md) and the [release checklist](RELEASE_CHECKLIST.md) before considering distribution.
