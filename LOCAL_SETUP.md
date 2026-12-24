# Windows setup
 
 Run setup-database.bat for hidden local prompts and database provisioning without npm or Maven. Existing roles with passwords require their current credentials. The private .env is ignored. Use setup-local.bat for the full local setup, including migration and demo startup. It reuses an installed Vite. Never paste passwords into logs or chat.
 
 The Maven launcher reuses the Windows user .m2 repository when the Boot parent is present and there is no user settings.xml. Set LOCAL_MAVEN_REPO to a compatible writable repository path for an explicit override. The original dependency install command only prefetches the local slice. It cannot certify compilation, integration tests or optional dependencies. With the application stopped, fix-maven-and-build.bat verifies the local slice first and then the full reactor. Full verification may need Maven Central for optional modules.
 
 Run run-complete-verification.bat to rebuild and start. Inspect reports/local-verification-report.txt. The report includes per-check errors and exit codes. Without .env the frontend checks can still run. Database-backed checks require setup. Run stop-local.bat before switching projects.
 


## Windows quick start
 
 Use JDK 21, Maven 3.9.x, Node 24 with npm, Windows PowerShell 5.1 and your existing PostgreSQL 18 installation at localhost port 5435. Open this folder in Explorer. Run one project at a time.
 
 1. Run check-prerequisites.bat. Run install-dependencies.bat to populate caches separately. Initial downloads require access to Maven Central and npm.
 2. Run setup-local.bat. Enter the existing postgres password only in the hidden local prompt. Setup checks server version, preserves existing databases and creates missing ones. Passwordless project roles receive initial random credentials. Existing passwords are requested locally if missing from the ignored .env. For mismatches correct DB_PASSWORD or TEST_DB_PASSWORD in .env.
 3. Use start-local.bat, restart-local.bat and stop-local.bat. The JVM starts at 64 MiB and caps heap at 384 MiB. Open http://localhost:5181 with backend http://localhost:8181, [health](http://localhost:8181/actuator/health) and [Swagger](http://localhost:8181/swagger-ui/index.html).
 4. With LOCAL_DEMO_SEED=true, use customer1@payment.local or admin@payment.local and read DEMO_PASSWORD or ADMIN_PASSWORD privately in .env. Existing seeded password hashes are preserved. If a previous .env was lost, newly generated demo passwords cannot unlock old accounts.
 5. Run test-local.bat for local tests. For a clean rebuild and launch use verify-all-local.bat and inspect logs/verification.txt. Run run-performance-tests.bat only against the dedicated test database.
 
 The main database is digital_payment_db with role payment_app. Tests use digital_payment_test_db with payment_test. DB_HOST, DB_PORT, DB_NAME, DB_USERNAME, DB_PASSWORD and TEST_DB_NAME, TEST_DB_USERNAME, TEST_DB_PASSWORD configure access. JWT_SECRET is generated once. Scripts load .env into the process. Keep it private.
 
 ## IntelliJ IDEA or Eclipse

[IDE setup guide](docs/IDE_SETUP.md)
 
 Import backend/pom.xml as Maven, choose JDK 21 and the local-backend classpath, then run com.rutvik.payment.local.LocalApplication. Set profile local, backend working directory, VM options -Xms64m -Xmx384m and the variables from .env in a private run configuration. Run npm.cmd run dev from frontend. Keep optional gateway configuration separate.
 
 ## Manual tests
 
 Open a terminal in backend. Load the test database variables and JWT_SECRET first. Use .\mvnw.cmd -pl local-backend -am clean verify for the local module. Full .\mvnw.cmd clean verify includes optional modules. Run npm.cmd ci only for missing or invalid dependencies. Run npm.cmd run build, npm.cmd run lint and npm.cmd run test from frontend. Lint currently checks TypeScript. JaCoCo output after verify belongs in backend/local-backend/target/site/jacoco.

## Local execution on Windows

Run `run-complete-verification.bat` from the project root in CMD. Use JDK 21 with JAVA_HOME, the bundled Maven 3.9 wrapper, Node and PostgreSQL 18.4 on localhost port 5435. Enter secrets only at the hidden local setup prompts. Keep .env private. Install frontend dependencies only if missing or invalid.

| Purpose | Local URL |
|---|---|
| React | http://localhost:5181 |
| Backend | http://localhost:8181 |
| Health | http://localhost:8181/actuator/health |
| OpenAPI UI | http://localhost:8181/swagger-ui/index.html |

`start-local.bat` and `restart-local.bat` replace this project's managed processes. The launcher pins both ports, verifies PostgreSQL and the executable JAR, polls health, probes the proxy and tests CORS. Use `verify-startup.bat` for a running instance and `stop-local.bat` to finish. `test-local.bat` stops the managed app before clean verification. The complete verifier starts the app again and writes sanitized files in reports. Set LOCAL_NO_BROWSER=1 for unattended execution.

The launcher reads the root .env. Vite development uses the fixed port with strictPort. Open localhost in the browser to match the allowed origin. Share only .env.example. The scripts under scripts/common.* describe a separate optional Compose environment.
