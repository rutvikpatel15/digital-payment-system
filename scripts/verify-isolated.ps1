# Run in a dedicated powershell.exe process. All credentials are per-run.
param([string]$PgBin = 'C:\Program Files\PostgreSQL\18\bin', [switch]$BackendOnly, [switch]$Benchmark)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot)
function Get-FixturePort {
    $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
    try {
        $listener.Start()
        $port = $listener.LocalEndpoint.Port
        if ($port -in 5435,5181,8181) { throw 'Reserved application port' }
        return $port
    } finally { $listener.Stop() }
}
function Invoke-FixtureProgram([string]$Name, [string[]]$Arguments) {
    & (Join-Path $PgBin "$Name.exe") @Arguments
    if ($LASTEXITCODE) { throw "$Name failed ($LASTEXITCODE)" }
}
function Read-FixtureSql([string]$Database, [string]$Sql) {
    Invoke-FixtureProgram psql @('-X','-w','-At','-v','ON_ERROR_STOP=1','-d',$Database,'-c',$Sql)
}
if ((Invoke-FixtureProgram initdb @('--version')) -notmatch 'PostgreSQL\) 18\.') { throw 'PostgreSQL 18 required' }
if (Get-ChildItem Env: | Where-Object Name -match '^(SPRING_|PGSERVICE|PGHOSTADDR|PGOPTIONS|FLYWAY_|MAVEN_ARGS|JAVA_TOOL_OPTIONS|JDK_JAVA_OPTIONS)') {
    throw 'Use a clean shell without Spring, Flyway, Java or database overrides'
}
$run = [guid]::NewGuid().ToString('N')
$dir = (New-Item -ItemType Directory -Path "target\fixture-$run").FullName
$data = Join-Path $dir 'data'
$pw = Join-Path $dir 'bootstrap'
$env:PGHOST = $env:DB_HOST = '127.0.0.1'
$env:PGPORT = $env:DB_PORT = $env:PAYMENT_FIXTURE_PORT = [string](Get-FixturePort)
$env:PGUSER = $env:TEST_DB_USERNAME = "fixture_$run"
$env:PGPASSWORD = $env:TEST_DB_PASSWORD = [guid]::NewGuid().ToString('N')
$env:JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$env:LOCAL_DEMO_SEED = 'false'
$env:SPRING_PROFILES_ACTIVE = 'test'
$env:SPRING_CONFIG_LOCATION = 'classpath:/'
$env:WEBHOOK_MASTER_KEY = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$env:WEBHOOK_TEST_LOOPBACK = 'true'
$env:WEBHOOK_DESTINATIONS = ''
$env:WEBHOOKS_INITIAL = '3600000'
$started = $false
$app = $null
try {
    [IO.File]::WriteAllText($pw,$env:PGPASSWORD)
    try {
        Invoke-FixtureProgram initdb @('-D',$data,'-U',$env:PGUSER,'--auth=scram-sha-256',"--pwfile=$pw",'--encoding=UTF8','--locale=C') | Out-Null
    } finally { Remove-Item -LiteralPath $pw -Force }
    Invoke-FixtureProgram pg_ctl @('-D',$data,'-l',"$dir\postgres.log",'-o',"-h 127.0.0.1 -p $env:PGPORT",'-w','start')
    $started = $true
    $actual = Read-FixtureSql postgres 'SHOW data_directory'
    if ([IO.Path]::GetFullPath($actual) -ne $data -or
        (Read-FixtureSql postgres 'SELECT inet_server_port()') -ne $env:PGPORT -or
        (Read-FixtureSql postgres 'SHOW server_version_num') -notmatch '^18\d{4}$') {
        throw 'Cluster identity check failed'
    }
    foreach ($database in 'digital_payment_test_db','wallet_fixture') {
        Invoke-FixtureProgram createdb @('-w',$database)
        if ((Read-FixtureSql $database 'SELECT current_database()') -ne $database) { throw 'Wrong database' }
    }
    Write-Host "Verified isolated PostgreSQL 18 on $env:PGPORT"
    if ($Benchmark) {
        $env:BENCH_RUN=$run
        $env:PAYMENT_RECEIVER_PORT=[string](Get-FixturePort)
        & mvn.cmd -B -ntp -f backend/local-backend/pom.xml -Pbenchmark test '-Dtest=PaymentBenchmark' '-Djacoco.skip=true' '-DargLine=-Xmx768m'
        if ($LASTEXITCODE) { throw 'Performance verification failed' }
        return
    }
    & mvn.cmd -B -ntp -f backend/pom.xml verify '-Djacoco.append=false' '-Dlocal.load=false'
    if ($LASTEXITCODE) { throw 'Backend verification failed' }
    foreach ($item in @('digital_payment_test_db:auth_schema','wallet_fixture:public')) {
        $database,$schema = $item.Split(':')
        $versions = Read-FixtureSql $database "SELECT version FROM $schema.flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank"
        if ($schema -eq 'auth_schema' -and $versions -notcontains '6') { throw 'Missing webhook migration' }
        Write-Host "$database applied migrations $versions"
        if (!$versions) { throw 'Missing migrations' }
    }
    # Read-only plan evidence on this run's synthetic rows. No timing thresholds on a small fixture.
    $fixtureDb = 'digital_payment_test_db'
    $sample = Read-FixtureSql $fixtureDb 'SELECT id FROM wallet_schema.wallets ORDER BY id LIMIT 1'
    $wallet = [guid]::Parse($sample).ToString()
    $plans = [ordered]@{
        owner = "SELECT owner_id FROM wallet_schema.wallets WHERE id='$wallet'"
        wallet = "SELECT id,owner_id,balance,version FROM wallet_schema.wallets WHERE id='$wallet'"
        history = "SELECT * FROM transaction_schema.transfers WHERE source_wallet='$wallet' OR destination_wallet='$wallet' ORDER BY created_at DESC,id LIMIT 20"
        payments = "SELECT * FROM payment_schema.payments WHERE source_wallet='$wallet' ORDER BY created_at DESC,id LIMIT 20"
    }
    foreach ($name in $plans.Keys) {
        $sql = $plans[$name]
        Read-FixtureSql $fixtureDb "EXPLAIN (ANALYZE, BUFFERS) $sql" | Set-Content -LiteralPath "$dir\plan-$name.txt" -Encoding UTF8
    }
    if (!$BackendOnly) {
        $env:SERVER_PORT = [string](Get-FixturePort)
        do { $receiver = Get-FixturePort } while ($receiver -eq $env:SERVER_PORT)
        $env:PAYMENT_RECEIVER_PORT = [string]$receiver
        $env:WEBHOOK_DESTINATIONS = "http://127.0.0.1:$receiver/events"
        $env:WEBHOOKS_INITIAL = '200'
        $env:WEBHOOKS_POLL = '150'
        $env:WEBHOOKS_ATTEMPTS = '3'
        $env:JOBS_INITIAL = '200'
        $env:LOCAL_OUTBOX_POLL_MS = '200'
        $jar = 'backend\local-backend\target\local-backend-1.0.0.jar'
        $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
        $app = Start-Process $java -ArgumentList '-jar',$jar -PassThru -WindowStyle Hidden -RedirectStandardOutput "$dir\app.log" -RedirectStandardError "$dir\error.log"
        $ready = $false
        for ($i=0; $i -lt 90; $i++) {
            if ($app.HasExited) { throw 'Test application exited' }
            try {
                $health = Invoke-RestMethod "http://127.0.0.1:$env:SERVER_PORT/actuator/health" -TimeoutSec 2
                if ($health.status -eq 'UP') { $ready = $true; break }
            } catch { Start-Sleep -Seconds 1 }
        }
        if (!$ready -or !(Get-NetTCPConnection -State Listen -LocalPort $env:SERVER_PORT -OwningProcess $app.Id)) { throw 'Cannot verify fixture API listener' }
        $env:PAYMENT_FIXTURE_API_PORT = $env:SERVER_PORT
        & mvn.cmd -B -ntp -f payment-sdk-java/pom.xml verify '-Djacoco.append=false'
        if ($LASTEXITCODE) { throw 'SDK verification failed' }
    }
} finally {
    try {
        if ($app -and !$app.HasExited) { $app.Kill(); $app.WaitForExit() }
    } finally {
        if ($started) {
            Invoke-FixtureProgram pg_ctl @('-D',$data,'-m','fast','-w','stop')
            $expected = Join-Path (Resolve-Path '.').Path "target\fixture-$run\data"
            if ((Resolve-Path -LiteralPath $data).Path -eq $expected -and
                !(Test-Path -LiteralPath "$data\postmaster.pid") -and
                (Get-Content -LiteralPath "$data\PG_VERSION" -Raw).Trim() -eq '18') {
                Remove-Item -LiteralPath $data -Recurse -Force
            }
        }
    }
}
