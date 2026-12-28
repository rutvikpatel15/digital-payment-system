# Local development

Start with [the disposable demo](DEMO_GUIDE.md). For persistent Windows development use a dedicated PostgreSQL 18 installation on localhost port 5435. These commands provision and migrate two project databases and retain data. Do not point them at shared or production data.

```powershell
.\check-prerequisites.bat
.\install-dependencies.bat
.\setup-local.bat
.\start-local.bat
.\status-local.bat
.\stop-local.bat
```

Setup asks for the postgres administrator password locally when necessary, provisions roles and schemas, verifies credentials, builds, starts briefly and stops. On first setup leave .env absent so the launcher generates random credentials. Existing settings are preserved. Resolve incomplete files using [configuration](CONFIGURATION.md). Keep private values out of support tickets.

| Service | Persistent address |
|---|---|
| Frontend | http://localhost:5181 |
| Local API | http://localhost:8181/api/v1 |
| Health | http://localhost:8181/actuator/health |
| Swagger | http://localhost:8181/swagger-ui/index.html |
| OpenAPI | http://localhost:8181/v3/api-docs |
| PostgreSQL | localhost port 5435 |

The frontend origin must match CORS. Use Register or a seeded account such as customer1@payment.local with DEMO_PASSWORD when enabled. Admin reports require admin@payment.local with ADMIN_PASSWORD. The launcher refuses an occupied application port. Use restart-local.bat for an intentional restart and stop-local.bat for owned processes. Menu entries 13–15 refer to persistent mode.

For compile-only work use `mvn -f backend/pom.xml package -DskipTests`, `npm.cmd --prefix frontend ci` and `npm.cmd --prefix frontend run build`. The Windows backend launcher also uses the Maven wrapper. The full regression workflow uses mvn.cmd on PATH. Menu options 8–11 run verification, SDK tests, frontend tests and a bounded benchmark. Legacy test-local and verify-all-local depend on provisioned databases. Prefer [isolated tests](TESTING.md) for contributions.

[Windows setup details](../LOCAL_SETUP.md) · [Diagnostics](TROUBLESHOOTING.md) · [Developer menu](../developer-menu.bat)
