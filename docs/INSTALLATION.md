# Installation

Use JDK 21, Maven 3.9.x, Git, PostgreSQL 18 server tools and Node.js 24 LTS with npm. The Windows demo accepts Node 22.12 or newer. The backend pins Spring Boot 3.5.16. Use the frontend lockfile. No global Vite, application server, Docker, broker or cache installation is required.

```sh
git clone https://github.com/rutvikpatel15/digital-payment-system.git
cd digital-payment-system
java -version
javac -version
mvn -version
node --version
npm --version
```

## Windows 11 tested with PowerShell 5.1

Set JAVA_HOME to the JDK directory in Windows Environment Variables. Add its bin directory and Maven bin to PATH. Open a new terminal. The standard PostgreSQL 18 installer directory is detected on Windows. For another location put initdb, psql, createdb and pg_ctl from the same 18 installation on PATH. A running Windows database service is only needed for persistent mode.

```powershell
.\developer-menu.bat -Choice 1
.\start-demo.bat
```

See [Quick start](../QUICK_START.md) for UI steps. Run `.\stop-demo.bat` in a second shell. For a persistent instance, see [local development](LOCAL_DEVELOPMENT.md).

## Linux, unverified

Use your distribution's JDK 21 and PostgreSQL 18 server packages and install Maven 3.9 and Node 24. On Debian-style installations the server tools may require the following PATH entry. Run as an ordinary user.

```sh
export PATH="/usr/lib/postgresql/18/bin:$PATH"
export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
```

## macOS, unverified

Install a JDK 21 distribution registered with macOS. With Homebrew PostgreSQL 18 and Node 24 already installed, use the following shell environment.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$(brew --prefix postgresql@18)/bin:$(brew --prefix node@24)/bin:$PATH"
```

## Linux and macOS manual local run, unverified

Use Bash, OpenSSL and a new private cluster. The Windows batch files are specific to Windows. These steps use the standard local ports and require them to be free. Stop on errors. The subshell keeps credentials local. The temporary database remains available for inspection after shutdown. Only the Windows demo automates removal.

```bash
(
set -eu
umask 077
initdb --version | grep '18\.'
mvn -B -f backend/local-backend/pom.xml package -DskipTests
work=$(mktemp -d)
echo "Private cluster at $work"
export DB_USERNAME=demo DB_NAME=digital_payment_db DB_HOST=127.0.0.1 DB_PORT=5435
export DB_PASSWORD=$(openssl rand -hex 32) JWT_SECRET=$(openssl rand -hex 32)
export SPRING_PROFILES_ACTIVE=local LOCAL_DEMO_SEED=false SERVER_PORT=8181
export LOCAL_CORS_ORIGIN=http://localhost:5181 WEBHOOK_DESTINATIONS=''
printf '%s\n' "$DB_PASSWORD" > "$work/password"
initdb -D "$work/data" -U demo -A scram-sha-256 --pwfile="$work/password" -E UTF8
pg_ctl -D "$work/data" -l "$work/postgres.log" -o "-h 127.0.0.1 -p 5435 -k $work" -w start
trap 'pg_ctl -D "$work/data" -m fast -w stop' EXIT
PGPASSWORD="$DB_PASSWORD" createdb -h 127.0.0.1 -p 5435 -U demo digital_payment_db
java -jar backend/local-backend/target/local-backend-1.0.0.jar
)
```

In a second terminal from the repository root run:

```bash
npm --prefix frontend ci
VITE_API_BASE_URL=http://127.0.0.1:8181 npm --prefix frontend run dev
```

Visit http://localhost:5181 and http://127.0.0.1:8181/swagger-ui/index.html. Register two customers in separate browser profiles and follow [the payment steps](../QUICK_START.md) using the other customer's wallet ID. Use Ctrl+C in each terminal. The backend subshell stops its own database. Keep the temporary directory private.

Run `mvn -f payment-sdk-java/pom.xml verify`, `npm --prefix frontend run test` and `npm --prefix frontend run build` from the root. SDK live tests require the isolated Windows runner. Avoid running database tests against an existing application database.

## Local distribution

For a Java consumer, follow the [SDK quick start](SDK_QUICKSTART.md). For local artifacts, use [release rehearsal](RELEASE.md) in a clean configuration. Keep personal frontend environment files outside that checkout. The backend archive uses the existing configuration defaults. Use the disposable demo for testing instead of starting the JAR against a persistent database.

### Which Windows workflow should I use?

For a first visit use `.\developer-menu.bat` options 1 and 12 or follow the [disposable walkthrough](../QUICK_START.md). Skip persistent database configuration for that route. Stop the demo before verification to release the executable JAR. If a check fails, start with [troubleshooting](TROUBLESHOOTING.md). For repeat development with retained data follow [local development](LOCAL_DEVELOPMENT.md) and [configuration](CONFIGURATION.md).
