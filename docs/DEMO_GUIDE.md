# Disposable Windows demo

Double-click [start-demo.bat](../start-demo.bat), choose 12 in the [developer menu](../developer-menu.bat), or run from the project root:

```powershell
.\start-demo.bat
```

Use a fresh PowerShell session without Spring, Flyway, PostgreSQL service or JVM injection overrides. The runner uses installed server tools, not a running PostgreSQL service. It installs missing frontend dependencies, packages the local backend, initializes a new PostgreSQL 18 cluster under target/fixture-GUID, checks its identity and port, and runs Flyway. The test profile uses a generated account and password. No personal .env is required.

The demo probes the health endpoint, Swagger UI, OpenAPI, CORS, the frontend listener and Vite proxy. It runs [a payment journey](../scripts/payment-example.ps1) and checks the collection against the generated schema. It prints dynamic addresses, a temporary login and a recipient wallet. Keep the console private. The account starts the interactive session with INR 95 after the sample deposit, transfer and refund. Use [Quick start](../QUICK_START.md) to make another purchase. Outbound webhook destinations are disabled here. The full isolated SDK tests use a separate local receiver.

Run [stop-demo.bat](../stop-demo.bat) from a second window in the same checkout. A stop flag tells the owning process to shut down its frontend and backend, stop its own PostgreSQL instance and check the directory identity before cleaning up. Wait for the confirmation. Never close the hosting terminal forcibly. If the runner was interrupted, inspect the matching fixture log and process identity before taking action. Persistent stop-local.bat is separate.

## Noninteractive verification

```powershell
.\start-demo.bat -Smoke
.\start-demo.bat -Smoke -Examples
```

The second form also runs the Spring SDK consumer tests against simulated funds. Smoke suppresses login output and stops automatically. Logs and the exported OpenAPI document remain in the ignored fixture directory. The dynamic URLs expire on shutdown. Run only one demo at a time. Use -PgBin with the PostgreSQL 18 bin directory if detection fails.
