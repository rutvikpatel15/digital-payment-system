# Manual verification

There are two independent operations. Run the local gate while editing. Run the dispatch command only when you intend to request a GitHub-hosted run. No hooks are installed. The repository has no release, deployment or publication step in these workflows.

## Verify the working copy

Use Windows PowerShell 5.1 from the repository root with [the documented tools](INSTALLATION.md), JDK 21, Maven 3.9.x, Node 24 and PostgreSQL 18 server utilities. Stop local development processes that hold build artifacts open.

~~~powershell
.\verify-before-ci.bat
~~~

This accepts staged, unstaged and new files. It includes npm ci, which rebuilds frontend/node_modules from the lockfile. Dependency downloads may require network access. Local verification never dispatches a workflow. Check the exit code and [gate summary](QUALITY_GATES.md). Resolve any failed or incomplete check before proceeding.

## Verify a synchronized commit and request a run

Review, commit and push the intended changes yourself. On a clean main branch choose **one** of these commands. Each runs the local checks again for the exact synchronized revision.

~~~powershell
.\run-ci.bat -DryRun
.\run-ci.bat
.\run-ci.bat -Workflow performance
.\run-ci.bat -Workflow release
~~~

Dry run fetches but never dispatches. The default selects regression verification. The other options select separate workflows. A normal push or pull request does not select any of them once these workflow definitions are in effect. Existing branches with earlier YAML may still have automatic triggers. Dependabot schedules are independent of Actions entry points.

## Execution boundaries

~~~mermaid
flowchart TD
  Local[verify-before-ci] --> Checks[Local tests and quality gates]
  Checks --> Result[Exit code and summary]
  Manual[run-ci] --> Sync{Clean main equals remote}
  Sync -->|yes| Verify[Run local gate for recorded SHA]
  Sync -->|no| Stop[Stop]
  Verify --> Match{Passed and same clean SHA}
  Match -->|no| Stop
  Match -->|yes| Choice{Dry run}
  Choice -->|yes| Stop
  Choice -->|no| Request[GitHub CLI dispatch]
  Request --> Guard{Input matches main event SHA}
  Guard -->|yes| Hosted[Verify checked out revision]
  Guard -->|no| Stop
~~~

See [GitHub setup](GITHUB_ACTIONS.md), [quality gates](QUALITY_GATES.md) and [failure recovery](BUILD_TROUBLESHOOTING.md).
