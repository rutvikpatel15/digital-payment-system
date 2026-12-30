# Running GitHub Actions deliberately

All three entry points use workflow_dispatch with a required verified_sha string. The guard checks refs/heads/main and the exact lowercase 40-character event SHA before allowing checkout and build. The Windows job checks out that SHA with persisted Git credentials disabled. The event revision remains fixed even if main advances while the job is running.

| Workflow | Requested operation | Output |
|---|---|---|
| [ci.yml](../.github/workflows/ci.yml) | Full local-equivalent verification on Windows | Test counts, coverage, frontend size and Spring checks |
| [performance.yml](../.github/workflows/performance.yml) | Phase 7 runner with 1, 5 and 10 clients, 1,000 records and maximum concurrency 10 | CSV, JSON, HTML and throughput summary after invariant checks |
| [release.yml](../.github/workflows/release.yml) | Maven clean for both builds, full verification, JAR inspection and frontend packaging | Two JARs, frontend ZIP and SHA256SUMS for inspection |

## Operator procedure

1. The files must exist on the GitHub default branch. Confirm Actions is enabled and the operator has permission to dispatch. Verify the checkout and local prerequisites in [CI instructions](CI_CD.md).
2. If needed, install [GitHub CLI](https://cli.github.com/) yourself. Use `gh auth login --hostname github.com` and `gh auth status --hostname github.com`. Never put a token in this repository.
3. Run `.\run-ci.bat -DryRun` for a complete preflight. To explicitly request CI, run `.\run-ci.bat` or specify the desired workflow. It checks the origin, clean main branch and fetched main before and after local verification. It uses the [workflow dispatch API](https://docs.github.com/en/rest/actions/workflows#create-a-workflow-dispatch-event) through gh and queries the returned run ID. A queued status is not a successful build.
4. Without gh, use a successful dry run. Compare `git rev-parse HEAD` with `git ls-remote origin refs/heads/main` again and check `git status --porcelain` is empty. Choose Actions, the desired workflow, Run workflow, branch main and paste the verified SHA. If anything changed, verify again. The UI cannot prove that an operator ran local checks. This is an operator responsibility.

## Runner and artifacts

The [composite action](../.github/actions/verify/action.yml) uses read-only contents permission inherited from the caller and pinned official setup, checkout and artifact actions. Review updates to pins against the official repositories. Maven and npm caches are keyed from project manifests. The hosted Windows runner provisions PostgreSQL 18 tools through Chocolatey if missing. Only a disposable cluster initialized by the existing fixture receives tests. No laptop Docker or hosted database credentials are required.

The runner retains selected evidence for seven days. It excludes raw Surefire XML, environment dumps, application logs and PostgreSQL data. Treat JARs and coverage source views as repository content. Release rehearsal computes file digests without signing, tagging or publishing. Partner services, repository settings and deployment credentials are outside these jobs.

The [benchmark methodology](PERFORMANCE.md) describes traffic and financial checks. Hosted timings are specific to that runner. Never combine them with local figures as equivalent hardware.
