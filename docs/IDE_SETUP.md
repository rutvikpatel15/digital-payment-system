# IntelliJ IDEA and VS Code

Open these directories as two independent workspaces. The repository root holds Windows launchers, database setup scripts, documentation and the private .env. The application uses one Spring process, Vite and PostgreSQL 18.4 on localhost port 5435.

## First run

Use setup-local.bat at the repository root for initial database and credential setup. An existing installation can keep its private .env. The database administrator login is only for setup. Leave any BAT-launched instance stopped when running the same application from the IDE.

## IntelliJ IDEA

1. Use File > Open and select **backend**. Open pom.xml as a Maven project if prompted. In the Maven tool window select Reload All Maven Projects. Expect 9 child modules including local-backend, api-gateway and coverage-report.
2. In Project Structure set the project SDK to JDK 21. In Settings > Build Tools > Maven choose the Maven wrapper (3.9.16). Select JDK 21 as the importer and runner JDK.
3. In Run > Edit Configurations create an Application configuration. Choose the local-backend main classpath and **com.rutvik.payment.local.LocalApplication**. The source file is [LocalApplication.java](../backend/local-backend/src/main/java/com/rutvik/payment/local/LocalApplication.java). Set working directory to the backend folder. Use VM options -Xms64m -Xmx384m -XX:ActiveProcessorCount=2.
4. Load the parent directory's private .env via the IDE environment file picker or set its values in a private run configuration. Use SPRING_PROFILES_ACTIVE=local, DB_HOST=localhost, DB_PORT=5435, DB_NAME=digital_payment_db, DB_USERNAME=payment_app, DB_PASSWORD and JWT_SECRET. Use LOCAL_DEMO_SEED=true only with the generated DEMO_PASSWORD and ADMIN_PASSWORD. Do not store credentials in shared run files.
5. For verify, supply TEST_DB_NAME=digital_payment_test_db, TEST_DB_USERNAME=payment_test and TEST_DB_PASSWORD. Run the local application only. The other modules are optional separate services.

### Backend terminal alternative

Use Windows PowerShell in backend with the same environment variables already loaded. Maven and Spring Boot do not automatically read the repository .env. The root BAT launchers load it for you.

```powershell
Set-Location -LiteralPath 'backend'
.\mvnw.cmd -pl local-backend -am clean verify
.\mvnw.cmd -pl local-backend spring-boot:run
```

[Backend](http://localhost:8181) / [Health](http://localhost:8181/actuator/health) / [Swagger UI](http://localhost:8181/swagger-ui/index.html)

## VS Code

Open **frontend** with File > Open Folder. The API defaults to http://localhost:8181. An optional frontend/.env.local may set VITE_API_BASE_URL to that origin. Only public browser settings belong there. Keep database and JWT secrets in the repository root .env.

```powershell
Set-Location -LiteralPath 'frontend'
npm.cmd install
npm.cmd run build
npm.cmd run test
npm.cmd run dev
```

Visit [the frontend](http://localhost:5181). The Vite development server uses a fixed port. If a port is occupied, check which application owns it before starting another instance.

## Windows launcher alternative

From the repository root run start-local.bat to start both processes. Use stop-local.bat for instances launched this way. Stop IDE runs with the IDE controls. Keep the working directory at the repository root for database and administration scripts.


 ## Shared local run configuration
 
 Open backend. Use the Maven wrapper with JDK 21 and reload all modules. Select Payment Local in the run selector. The shared .run/Local.run.xml launches com.rutvik.payment.local.LocalApplication on module local-backend using the backend working directory and profile local. Generate the private repository-root .env with setup-database.bat before running. The configuration imports it as Java properties. For existing passwords containing property escapes such as backslashes, use the PowerShell launcher with literal values instead. Never put passwords in the shared XML.
 
 Open frontend separately, run npm.cmd run dev, then visit http://localhost:5181. Check http://localhost:8181/actuator/health and http://localhost:8181/swagger-ui/index.html. The XML and parent paths were validated statically. IDE import and the Run button require local verification.

## Run configuration cross-check

Use `--spring.profiles.active=local --server.port=8181` with the local module. Use http://localhost:5181 in the browser. The normal database is digital_payment_db. Use profile test only with digital_payment_test_db. Stop the managed instances before starting a debug session.
