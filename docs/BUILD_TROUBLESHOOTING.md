# Build and dispatch troubleshooting

| Symptom | Recovery |
|---|---|
| Java version mismatch | Compare javac -version and mvn.cmd -version with JAVA_HOME. Use JDK 21 for both |
| npm ci fails | Stop Vite, check registry access and confirm the lockfile matches package.json. Avoid unrelated upgrades |
| PostgreSQL startup failure | Check PostgreSQL 18 server tools and temporary directory access. Use a fresh shell without database or Spring overrides. Never redirect tests to the application database |
| Interrupted fixture | Check the run-specific target/fixture directory and its postmaster.pid. Confirm the data directory and PID belong to that temporary instance before any shutdown. Never terminate a process by port alone |
| Maven or example failure | Inspect target/isolated-ci.log or target/examples-ci.log and the matching .stderr.log privately. Check the child exit code. Keep credentials and raw reports out of issues |
| Missing or stale reports | Verify the command completed, review failed and skipped suites and retry from a clean disposable checkout. Do not lower thresholds |
| Scan flags a credential | Stop, remove the sensitive value from the change and rotate any exposed secret. Follow [security guidance](../SECURITY.md) |
| Local dispatch refused | Check branch, origin URL, status and fetched main. Preserve unrelated changes. Resolve divergence manually and repeat verification |
| CLI missing or unauthorized | Use the [manual procedure](GITHUB_ACTIONS.md). Confirm the operator has write permission and the workflow is present on main |
| Dispatch response lost | Inspect Actions for the verified SHA before resubmitting. An HTTP timeout can occur after a run was created |
| Hosted setup fails | Check pinned action availability, Windows image, Chocolatey package access, PostgreSQL tools and cache status. Inspect the first failed step before requesting another run |
| Required CI remains pending on a PR | Manual workflows do not report automatic PR checks. Review repository rules with the owner rather than adding an automatic trigger |

See also [installation diagnostics](TROUBLESHOOTING.md).
