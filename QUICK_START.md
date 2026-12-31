# Run your first simulated payment

Rutvik Dhami · Digital Payment System

Install Git, JDK 21, Maven 3.9.x, PostgreSQL 18 including server tools, and Node.js 24 with npm. Set JAVA_HOME to the JDK. Docker, Redis and Kafka are optional for other deployment modes. See [installation](docs/INSTALLATION.md) for platform notes.

```powershell
git clone https://github.com/rutvikpatel15/digital-payment-system.git
cd digital-payment-system
.\check-prerequisites.bat
.\start-demo.bat
```

On Windows, double-click **start-demo.bat** for the same demo. It needs no existing database, .env or administrator password. If PostgreSQL is installed outside the usual directory, put its bin directory on PATH or pass `-PgBin` with the directory. Network access to Maven and npm registries may be needed for dependencies.

1. Wait for the printed frontend, API and Swagger addresses. Open the exact frontend origin. The ports change each run.
2. Sign in with the temporary customer shown in that console. The setup journey left INR 95 and a refunded payment. To create your own customer, use Register with a fresh synthetic email and a password of at least 12 characters.
3. Deposit demo funds. Use **Send payment** and paste the printed recipient wallet UUID. Enter 10, confirm once and wait for COMPLETED.
   If interrupted, sign back in and inspect **Latest tracked payment**. Use **Check payment status** for accepted payments or **Recover payment** and **Retry same request** to confirm an unsubmitted preparation. To stop a preparation choose **Retire checkout** and confirm. A conflict means refresh and review the server record.
4. Choose Refund and enter 3. After PARTIALLY_REFUNDED, refund again and leave the amount blank for the remaining 7. Check the history, receipt and ledger.
5. Keep the demo window open. From a second terminal at the repository root, run `.\stop-demo.bat` and wait for cleanup. No accounts survive.

For a reusable environment use [persistent local development](docs/LOCAL_DEVELOPMENT.md). For Linux and macOS use [the shell walkthrough](docs/INSTALLATION.md). The [documentation index](docs/README.md) covers the API, SDK and contribution workflow.

## Verify your checkout

```powershell
.\start-demo.bat -Smoke -Examples
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
npm.cmd --prefix frontend run test
npm.cmd --prefix frontend run build
```

To make a first read, substitute the printed backend origin at the prompt.

```powershell
$origin = Read-Host 'Demo backend origin including http and port'
Invoke-RestMethod "$origin/actuator/health"
Start-Process "$origin/swagger-ui/index.html"
```

Expect UP. The persistent setup uses frontend http://localhost:5181 and backend http://localhost:8181. Demo ports are temporary. Continue with the [merchant SDK walkthrough](docs/SDK_QUICKSTART.md) or [troubleshooting](docs/TROUBLESHOOTING.md).

The smoke command exercises the API, Spring consumer and frontend startup, then shuts down. The full verification runs Java and SDK tests on another fresh cluster. Run one Maven operation at a time in the same checkout.
