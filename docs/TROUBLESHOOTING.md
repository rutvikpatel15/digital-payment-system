# Windows troubleshooting
 
 - Existing schema NOTICE messages are expected. Database creation must run outside a transaction. Run script 01 in postgres and execute only the returned statements, separately.
 - If setup stopped at RandomNumberGenerator.Fill, rerun setup-local.bat. Passwordless roles are initialized once. An existing password is requested locally if no value was saved. If credentials disagree, correct the relevant password in .env. Existing passwords are preserved.
 - Verify registry access from the Windows session using Test-NetConnection repo.maven.apache.org -Port 443 and Test-NetConnection registry.npmjs.org -Port 443. Run install-dependencies.bat from an authorized network. Keep TLS verification enabled.
 - For a failed start inspect both backend logs in logs and verify localhost port 5435. Stop only this project's processes with stop-local.bat. Use pgAdmin to inspect auth_schema.flyway_schema_history. Never repair an unknown migration by dropping the database.

## Windows launch failures

* Run check-ports.bat and status-local.bat. A conflicting PID is diagnostic information. Do not terminate it unless you have verified its owner.
* If the JVM starts but the launcher cannot match its PID, check JAVA_HOME. The Oracle javapath shim can spawn a second JVM. The launcher invokes the JDK executable directly.
* For HTTP 403 on preflight, open the configured localhost site and check the named corsConfigurationSource bean. A protected admin route should still reject a customer.
* If Maven cannot find the parent POM, compare the JDK home directory for the current user with the location of the dependency cache. Set LOCAL_MAVEN_REPO to the existing repository directory. Never delete the cache to resolve an offline failure.
* A PostgreSQL 18 compatibility warning from this Flyway version was observed. Check actual migration success and health before diagnosing a startup failure.


## Diagnose onboarding failures

Run these checks in Windows PowerShell from the checkout.

```powershell
$PSVersionTable.PSVersion
$env:JAVA_HOME
Get-Command java,mvn,node,npm.cmd
java -version
mvn -version
node -v
npm.cmd -v
Get-NetTCPConnection -State Listen | Where-Object LocalPort -in 5181,8181,5435
Test-NetConnection localhost -Port 5435
Invoke-RestMethod http://localhost:8181/actuator/health
```

Use the printed demo URLs for temporary runs. A closed 5435 is normal without a persistent database.

| Symptom | Next step |
|---|---|
| Script parsing or execution policy error | Use Windows PowerShell 5.1 through the batch wrappers. Check Get-ExecutionPolicy -List and follow host policy. |
| Unsupported release 21 | Point JAVA_HOME at the JDK root, put its bin first on PATH and reopen the terminal. Verify Maven reports Java 21. |
| Maven resolution or missing SDK | Check proxy and mirror settings in Maven settings.xml. Follow [local SDK installation](SDK_GUIDE.md) before building a consumer. |
| Database refusal or authentication error | Verify the server and configured port first. Test the configured role with psql -W using the same host, port and database. Check configuration privately. |
| Migration validation fails | Confirm the target database and schema history with its owner. Restore the original applied migration from version control and use a new migration for changes. |
| Backend timeout or missing Swagger | Inspect the earliest backend exception and health before retrying. Check /v3/api-docs then /swagger-ui/index.html on the backend port. Allow dependency downloads to finish. |
| JWT startup failure or 401 | Check the configured signing secret is at least 32 bytes. Sign in again after key changes. Never print tokens or secrets. |
| npm install or Vite failure | Check npm.cmd config get registry and proxy connectivity. Stop the frontend before npm.cmd --prefix frontend ci. Run npm.cmd --prefix frontend run build to see TypeScript errors. |
| Browser CORS rejection | Match the exact scheme, host and port from startup. Do not mix localhost with 127.0.0.1. |
| Webhook absent | Demo delivery is disabled. For isolated receiver tests check the subscription, delivery history and signing secret as described in [webhooks](WEBHOOKS.md). |
| Pool acquisition timeout | Pause new load. Inspect counts with SELECT state, count(*) FROM pg_stat_activity GROUP BY state on your development instance. Investigate long transactions and blocked workers before changing pool size. |
