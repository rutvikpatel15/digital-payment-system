# Security

## Default local backend

Use synthetic data only. The API binds to loopback. Login, registration, refresh, minimal health and OpenAPI are public. The frontend origin is http://localhost:5181. Admin routes require ADMIN. A customer's profile and private resources require authorization. Access JWTs expire in 15 minutes. Rotation revokes the used refresh session. Logout revokes the refresh session. An issued access token can still be valid until expiry.

Keep .env and ignored runtime files private. Never include passwords or tokens in screenshots, issue reports or shared configuration. Local shutdown uses project files and has no public HTTP endpoint. Restrict write access to the working directory. Anonymous actuator info was rejected in tests.

## Publication checklist

Review the candidate files with `git add --dry-run .` and check for ignored files already in the index with `git ls-files -ci --exclude-standard`. Use synthetic IDs in examples. Inspect the rendered contents of screenshots before publication. Keep local reports, private keys, PostgreSQL data and runtime profiles outside Git.

## Separate optional services

This is a synthetic demo under development. The gateway verifies HMAC JWTs and checks ADMIN access for ledger and notification routes. The direct service endpoints still permit unauthenticated access and wallet ownership is not enforced; Compose binds host ports to loopback, but this is not an Internet-ready security boundary. Do not use real personal or financial data. Report vulnerabilities privately to the repository owner. Set strong PostgreSQL, JWT, and Grafana secrets in `.env`; never commit that file.
