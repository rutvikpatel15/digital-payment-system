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
