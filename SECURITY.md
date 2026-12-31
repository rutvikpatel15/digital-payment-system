# Security

## Default local backend

Use synthetic data only. The API binds to loopback. Login, registration, refresh, minimal health and OpenAPI are public. The frontend origin is http://localhost:5181. Admin routes require ADMIN. A customer's profile and private resources require authorization. Access JWTs expire in 15 minutes. Rotation revokes the used refresh session. Logout revokes the refresh session. An issued access token can still be valid until expiry.

Keep .env and ignored runtime files private. Never include passwords or tokens in screenshots, issue reports or shared configuration. Local shutdown uses project files and has no public HTTP endpoint. Restrict write access to the working directory. Anonymous actuator info was rejected in tests.

## Publication checklist

Review the candidate files with `git add --dry-run .` and check for ignored files already in the index with `git ls-files -ci --exclude-standard`. Use synthetic IDs in examples. Inspect the rendered contents of screenshots before publication. Keep local reports, private keys, PostgreSQL data and runtime profiles outside Git.

## Separate optional services

This is a synthetic demo under development. The gateway verifies HMAC JWTs and checks ADMIN access for ledger and notification routes. The direct service endpoints still permit unauthenticated access and wallet ownership is not enforced; Compose binds host ports to loopback, but this is not an Internet-ready security boundary. Do not use real personal or financial data. Report vulnerabilities privately to the repository owner. Set strong PostgreSQL, JWT, and Grafana secrets in `.env`; never commit that file.


## Scope and private disclosure

There is no published support matrix or guaranteed response deadline. Include the affected commit or SDK snapshot and whether the problem affects the local application or optional services. The project simulates payments and is unsuitable for real customer data or bank credentials.

1. Open this repository's **Security** tab. If **Report a vulnerability** is available, use it to send a private report. Include impact, the affected module, synthetic reproduction details and relevant configuration names only.
2. If private reporting is unavailable, use an existing verified private channel with the owner. If none is available, ask the owner to enable private reporting without revealing the problem. Withhold technical details until a private channel exists.
3. Avoid public issues, pull requests, workflow artifacts or screenshots containing sensitive details. Remove identifiers and secrets even from private reproductions. Coordinate disclosure after a fix can be reviewed.
4. If a secret was exposed, revoke or rotate it promptly and notify the owner privately. Removing a file from a later commit does not revoke a credential.

Use isolated verification and loopback mock receivers. Avoid untrusted changes with access to personal configuration. Maintainers should review dependency advisories, upstream changes, lockfile differences and affected tests before merging. Security-sensitive fixes require private coordination. See [GitHub's reporting instructions](https://docs.github.com/en/code-security/how-tos/report-and-fix-vulnerabilities/report-privately).

## Checkout and dependency handling

The local backend keeps the latest tracked payment intent with its owning wallet. Treat recipient identifiers, amounts, checkout keys, API headers and response bodies as sensitive diagnostic data. Do not copy them into issue reports, analytics or browser storage. Reauthenticate under the same account to recover. Always check the recorded payment before authorizing another submission.

Review [current dependency findings](docs/DEPENDENCIES.md) before distribution. The remaining Java advisory matches require assessment. npm audit results do not cover Maven packages. The optional OSV check transmits dependency coordinates to a public service. Review its scope before using it with private forks.

### Reporting checkout races

Record the affected operation, HTTP status and relative ordering of requests. Redact wallet IDs, checkout keys and authorization headers. Use only a disposable database and synthetic users. For the relevant invariants see [checkout recovery](docs/API_GUIDE.md). The [dependency review](docs/DEPENDENCIES.md) lists unresolved advisory matches.
