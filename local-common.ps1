param([Parameter(Mandatory)][ValidateSet('check','database','build','complete','setup','start','stop','test','install','verify','restart','performance','status','ports','cleanup','probe')][string]$Action)
$ErrorActionPreference='Stop'
$Project=$PSScriptRoot
 $Backend=Join-Path $Project 'backend'
 function Invoke-BackendMaven {
   Push-Location -LiteralPath $Backend
   try {
     $repo=Join-Path $env:USERPROFILE '.m2\repository'
      $options=@()
      if($env:LOCAL_MAVEN_REPO){
        $options=@("-Dmaven.repo.local=$env:LOCAL_MAVEN_REPO")
      } elseif(!(Test-Path (Join-Path $env:USERPROFILE '.m2\settings.xml')) -and
         (Test-Path (Join-Path $repo 'org\springframework\boot\spring-boot-starter-parent\3.5.16\spring-boot-starter-parent-3.5.16.pom'))){
        $options=@("-Dmaven.repo.local=$repo")
      }
      & (Join-Path $Backend 'mvnw.cmd') @options @args
     if($LASTEXITCODE -ne 0){throw "Backend Maven failed with exit code $LASTEXITCODE"}
   } finally {Pop-Location}
 }
$script:BackendPort=8181
$script:FrontendPort=5181
$Runtime=Join-Path $Project '.runtime'
$LockPath=Join-Path $Runtime 'startup.lock'
$Database='digital_payment_db'
$TestDatabase='digital_payment_test_db'
$Role='payment_app'
$TestRole='payment_test'
$LogDir=Join-Path $Project 'logs'
function Require([string]$name) {
  if(-not (Get-Command $name -ErrorAction SilentlyContinue)){
    throw "$name is required"
  }
}
function PsqlPath {
  $candidate='C:\Program Files\PostgreSQL\18\bin\psql.exe'
  if(Test-Path -LiteralPath $candidate){return $candidate}
  $command=Get-Command psql.exe -ErrorAction SilentlyContinue
  if($command){return $command.Source}
  throw 'Existing PostgreSQL 18 psql.exe was not found; inspect the installation path'
}
function PortOpen([int]$port){
  $client=[Net.Sockets.TcpClient]::new()
  try { $result=$client.BeginConnect('127.0.0.1',$port,$null,$null); return ($result.AsyncWaitHandle.WaitOne(1200) -and $client.Connected) }
  finally { $client.Close() }
}
function Check {
  if(!$env:JAVA_HOME -or !(Test-Path "$env:JAVA_HOME\bin\javac.exe")){
    throw 'JAVA_HOME must point to a JDK 21 installation'
  }
  foreach($name in @('java','javac','node','npm.cmd','mvn.cmd')){Require $name}
  if((& "$env:JAVA_HOME\bin\javac.exe" -version) -notmatch '^javac 21[.]'){throw 'Java 21 required'}
   if((& "$Backend\mvnw.cmd" -version | Select-Object -First 1) -notmatch 'Maven 3[.]9[.]'){throw 'Maven 3.9 required'}
   $psql=PsqlPath
   $pgVersion=& $psql --version
   if($pgVersion -notmatch 'PostgreSQL\) 18\.'){throw 'PostgreSQL 18 client required'}
   $maven=(& mvn.cmd --version) -join ' '
   if($maven -notmatch 'Apache Maven 3\.9\.' -or $maven -notmatch 'Java version: 21[.]'){throw 'Use Maven 3.9 with JDK 21'}
   $node=& node --version
   if($node -notmatch '^v(2[2-9]|[3-9][0-9])\.' -or [version]$node.TrimStart('v') -lt [version]'22.12.0'){throw 'Use Node 22.12+ or Node 24 LTS'}
   $npm=& npm.cmd --version
   Write-Host "Java 21, Maven 3.9, Node $node, npm $npm, $pgVersion"
   if($LASTEXITCODE){throw 'psql failed'}
  if($Action -eq 'check' -and !(PortOpen 5435)){
    Write-Warning 'Persistent mode needs PostgreSQL on localhost port 5435. start-demo.bat can run without that service.'
    return
  }
  if(-not (PortOpen 5435)){throw 'PostgreSQL is not accepting connections on localhost:5435'}
  $service=Get-Service postgresql-x64-18 -ErrorAction SilentlyContinue
  if($service -and $service.Status -ne 'Running'){throw 'PostgreSQL 18 Windows service is stopped'}
  Write-Host 'PASS: Java, Maven, Node, npm, PostgreSQL 18 and port 5435 are available'
}
function EnvFile {
  $seen=@{}
  $path=Join-Path $Project '.env'
  if(-not(Test-Path -LiteralPath $path)){throw "Missing $path. Run setup-local.bat first."}
  foreach($line in Get-Content -LiteralPath $path -Encoding UTF8){
    if($line -cmatch '^(DB_HOST|DB_PORT|DB_NAME|DB_USERNAME|DB_PASSWORD|TEST_DB_NAME|TEST_DB_USERNAME|TEST_DB_PASSWORD|JWT_SECRET|LOCAL_DEMO_SEED|DEMO_PASSWORD|ADMIN_PASSWORD|WEBHOOK_MASTER_KEY|WEBHOOK_DESTINATIONS|LOCAL_OUTBOX_POLL_MS|JOBS_WORKERS|JOBS_BATCH|WEBHOOKS_POLL|WEBHOOKS_WORKERS|WEBHOOKS_ATTEMPTS|LOGGING_LEVEL_ROOT|VITE_API_BASE_URL)=(.*)$'){
      if($seen.ContainsKey($Matches[1])){throw "Duplicate setting $($Matches[1])"}
      $seen[$Matches[1]]=$true
      [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process')
    }
  }
  if([Text.Encoding]::UTF8.GetByteCount([string]$env:JWT_SECRET) -lt 32){throw 'JWT_SECRET needs at least 32 UTF-8 bytes'}
  if($env:LOCAL_DEMO_SEED -eq 'true' -and ($env:DEMO_PASSWORD.Length -lt 12 -or $env:ADMIN_PASSWORD.Length -lt 12)){throw 'Seed passwords need 12 or more characters'}
  if($env:WEBHOOK_DESTINATIONS -and [Text.Encoding]::UTF8.GetByteCount([string]$env:WEBHOOK_MASTER_KEY) -lt 32){throw 'WEBHOOK_MASTER_KEY needs 32 bytes for enabled destinations'}
  foreach($key in 'LOCAL_OUTBOX_POLL_MS','JOBS_WORKERS','JOBS_BATCH','WEBHOOKS_POLL','WEBHOOKS_WORKERS','WEBHOOKS_ATTEMPTS'){
    $value=[Environment]::GetEnvironmentVariable($key)
    if($value -and $value -notmatch '^[1-9][0-9]{0,7}$'){throw "Use a positive integer for $key"}
  }
  $env:VITE_API_BASE_URL=$Server
  if($env:DB_HOST -ne 'localhost' -or $env:DB_PORT -ne '5435' -or $env:DB_NAME -ne $Database -or $env:TEST_DB_NAME -ne $TestDatabase -or $env:DB_USERNAME -ne $Role -or $env:TEST_DB_USERNAME -ne $TestRole){throw 'Check database names, roles and host in .env against .env.example'}
   foreach($name in @('DB_PASSWORD','TEST_DB_PASSWORD','JWT_SECRET')){
    if([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name,'Process'))){throw "$name is missing from .env"}
  }
}
function RandomSecret {
  $bytes=New-Object byte[] 48
  $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
  try { $rng.GetBytes($bytes) }
  finally { $rng.Dispose() }
  return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_')
}
function AdminPsql([string]$database,[string]$sql) {
  $psql=PsqlPath
  $result=$sql | & $psql -X -w -v ON_ERROR_STOP=1 -h localhost -p 5435 -U postgres -d $database -tA
  if($LASTEXITCODE -ne 0){throw "PostgreSQL administrative command failed in $database"}
  return $result
}
function ApplyFile([string]$database,[string]$file) {
  & (PsqlPath) -X -w -v ON_ERROR_STOP=1 -h localhost -p 5435 -U postgres -d $database -f (Join-Path $Project $file)
  if($LASTEXITCODE -ne 0){throw "SQL script $file failed in $database"}
}
function Read-LocalPassword([string]$login){
   $secure=Read-Host "Existing password for $login (saved in ignored .env)" -AsSecureString
   return [Net.NetworkCredential]::new('', $secure).Password
 }
 function Assert-LocalDatabase([switch]$TestOnly){
   $db=$Database
   $login=$Role
   $password=$env:DB_PASSWORD
   if($TestOnly){$db=$TestDatabase;$login=$TestRole;$password=$env:TEST_DB_PASSWORD}
   $previous=$env:PGPASSWORD
   try {
     $env:PGPASSWORD=$password
     $ok=& (PsqlPath) -X -w -h localhost -p 5435 -U $login -d $db -Atc "SELECT current_database()='$db' AND current_user='$login' AND current_setting('server_encoding')='UTF8' AND has_schema_privilege('auth_schema','CREATE')"
     if($LASTEXITCODE -or $ok -ne 't'){throw "Check $login password and grants for $db locally. Existing passwords were preserved."}
   } finally {$env:PGPASSWORD=$previous}
 }
 function Install-LocalDependencies {
   Push-Location $Project
   try {
     if(!(Test-Path 'frontend/node_modules/vite/bin/vite.js')){
     $verb=if(Test-Path 'frontend/package-lock.json'){'ci'}else{'install'}
     & npm.cmd $verb --prefix frontend --cache "$Project\.npm-cache" --no-audit
     if($LASTEXITCODE){throw 'npm dependency installation failed'}
     }
     Invoke-BackendMaven -pl local-backend -am dependency:go-offline
     if($LASTEXITCODE){throw 'Maven dependency resolution failed'}
   } finally {Pop-Location}
 }
 function Initialize-RoleSecret([string]$sql){
   $sql | & (PsqlPath) -X -w -q -v ON_ERROR_STOP=1 -h localhost -p 5435 -U postgres -d postgres 2>$null
   if($LASTEXITCODE){throw 'Could not initialize passwordless project role'}
 }
 function Initialize-LocalCredentials {
     $configured=@{}
     foreach($login in @($Role,$TestRole)){
       $state=AdminPsql 'postgres' "SELECT CASE WHEN rolsuper OR rolcreaterole OR rolcreatedb OR NOT rolcanlogin THEN 'unsafe' WHEN rolpassword IS NULL THEN 'empty' ELSE 'set' END FROM pg_authid WHERE rolname='$login'"
       if($state -notin @('empty','set')){throw "Unexpected role attributes for $login. Inspect in pgAdmin."}
       $configured[$login]=$state
     }
     $envPath=Join-Path $Project '.env'
    if(-not(Test-Path -LiteralPath $envPath)){
      $appSecret=RandomSecret;$testSecret=RandomSecret;$jwt=RandomSecret;$demo=RandomSecret;$adminDemo=RandomSecret
      if($configured[$Role] -eq 'set'){$appSecret=Read-LocalPassword $Role}
       if($configured[$TestRole] -eq 'set'){$testSecret=Read-LocalPassword $TestRole}
       $settings=@(
         'DB_HOST=localhost','DB_PORT=5435',"DB_NAME=$Database","DB_USERNAME=$Role","DB_PASSWORD=$appSecret",
        "TEST_DB_NAME=$TestDatabase","TEST_DB_USERNAME=$TestRole","TEST_DB_PASSWORD=$testSecret",
        'SPRING_PROFILES_ACTIVE=local',"JWT_SECRET=$jwt",'LOCAL_DEMO_SEED=true',"DEMO_PASSWORD=$demo","ADMIN_PASSWORD=$adminDemo",
        "VITE_API_BASE_URL=http://localhost:$BackendPort"
        "WEBHOOK_MASTER_KEY=$(RandomSecret)",'WEBHOOK_DESTINATIONS='
      )
      $stream=[IO.File]::Open($envPath,'CreateNew','Write','None')
      try {
        $bytes=[Text.Encoding]::UTF8.GetBytes(($settings -join [Environment]::NewLine)+[Environment]::NewLine)
        $stream.Write($bytes,0,$bytes.Length)
      } finally {$stream.Dispose()}
      Write-Host 'Created ignored .env. Keep local credentials private.'
    } else {
      Write-Host 'Using the existing .env without modifying it. Complete missing values manually.'
    }
    EnvFile
    foreach($pair in @(@($Role,$env:DB_PASSWORD),@($TestRole,$env:TEST_DB_PASSWORD))){
      if($configured[$pair[0]] -eq 'set'){continue}
       if($pair[1] -cnotmatch '^[A-Za-z0-9_-]{24,128}$'){throw 'For a passwordless role use a generated URL-safe secret in .env'}
       $login=$pair[0]
       $sql="DO `$`$ BEGIN IF EXISTS (SELECT FROM pg_authid WHERE rolname='$login' AND rolpassword IS NULL) THEN ALTER ROLE $login PASSWORD '$($pair[1])'; END IF; END `$`$;"
       Initialize-RoleSecret $sql
     }
} 
 function Setup {
  Check
  if(Test-Path "$Project\.env"){
    try {
      EnvFile
      Assert-LocalDatabase
      Assert-LocalDatabase -TestOnly
      $validCredentials=$true
    } catch {Write-Host 'Existing local settings need database verification.'}
  }
  if(!$validCredentials){
  if(!$env:PGPASSWORD){
  $admin=Read-Host 'Enter existing postgres administrator password (input hidden)' -AsSecureString
  $pointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($admin)
  try {$env:PGPASSWORD=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)}
  finally {[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)}
  }
  try {
    $serverVersion=AdminPsql 'postgres' 'SHOW server_version_num;'
    if(-not ($serverVersion -match '^18[0-9]{4}$')){throw "Expected PostgreSQL 18 server, found version number $serverVersion"}
    Write-Host "Connected to PostgreSQL 18 on localhost:5435"
    AdminPsql 'postgres' "DO `$`$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='$Role') THEN CREATE ROLE $Role LOGIN; END IF; IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='$TestRole') THEN CREATE ROLE $TestRole LOGIN; END IF; END `$`$;" | Out-Null
    foreach($name in @($Database,$TestDatabase)){
      $exists=AdminPsql 'postgres' "SELECT 1 FROM pg_database WHERE datname='$name';"
      if(-not $exists){
        AdminPsql 'postgres' "CREATE DATABASE $name;" | Out-Null
        Write-Host "Created $name"
      } else {Write-Host "Preserved existing $name"}
    }
    foreach($name in @($Database,$TestDatabase)){
      ApplyFile $name 'database/02-create-schemas.sql'
      ApplyFile $name 'database/03-create-users-and-permissions.sql'
    }
    Initialize-LocalCredentials
  } finally {Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue}
  }
  Push-Location $Project
  try {
    Assert-LocalDatabase
     Assert-LocalDatabase -TestOnly
     if($Action -eq 'database'){return}
      if(!(Test-Path (Join-Path $Project 'frontend/node_modules/vite/bin/vite.js'))){Install-LocalDependencies}
      StopProjectProcesses
      Assert-FreePorts
      & npm.cmd run build --prefix frontend
    if($LASTEXITCODE -ne 0){throw 'Frontend dependency installation failed'}
    Invoke-BackendMaven -pl local-backend -am verify
    if($LASTEXITCODE -ne 0){throw 'Maven build failed'}
    StartBackend
    try {
       WaitHealth
       if($env:LOCAL_DEMO_SEED -eq 'true'){
         $env:PGPASSWORD=$env:DB_PASSWORD
         try {
           $seed=& (PsqlPath) -X -w -h localhost -p 5435 -U $Role -d $Database -Atc "SELECT count(*) FROM auth_schema.accounts WHERE email IN ('customer1@payment.local','admin@payment.local')"
           if($LASTEXITCODE -or $seed -ne '2'){throw 'Could not verify demo identities'}
         } finally {Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue}
       }
       Write-Host 'Backend is ready. Database initialization checks completed.'
     }
    finally {StopProjectProcesses}
  } finally {Pop-Location}
}
function Get-LocalCommand($process) {
  try {
    $item=Get-CimInstance Win32_Process -Filter "ProcessId=$($process.Id)" -ErrorAction Stop
    if($item.CommandLine){return $item.CommandLine}
  } catch {
    # Restricted Windows sessions may deny WMI even for our own children.
  }
  if(-not ('LocalCommandLine' -as [type])){
    Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public static class LocalCommandLine {
    [DllImport("ntdll.dll")]
    static extern int NtQueryInformationProcess(IntPtr handle, int info, IntPtr buffer, int size, out int count);
    [DllImport("kernel32.dll", SetLastError=true)]
    static extern IntPtr OpenProcess(int access, bool inherit, int id);
    [DllImport("kernel32.dll")]
    static extern bool CloseHandle(IntPtr handle);
    public static string Read(int id) {
        var handle=OpenProcess(0x1000,false,id);
        if(handle==IntPtr.Zero) return null;
        var buffer=Marshal.AllocHGlobal(131072);
        try {
            int count;
            if(NtQueryInformationProcess(handle,60,buffer,131072,out count)!=0) return null;
            return Marshal.PtrToStringUni(Marshal.ReadIntPtr(buffer,IntPtr.Size),
                (ushort)Marshal.ReadInt16(buffer)/2);
        } finally { Marshal.FreeHGlobal(buffer); CloseHandle(handle); }
    }
}
'@
  }
  return [LocalCommandLine]::Read($process.Id)
}

$Info=Join-Path $Runtime 'process-info.json'
$Jar=Join-Path $Backend 'local-backend\target\local-backend-1.0.0.jar'
$Vite=Join-Path $Project 'frontend\node_modules\vite\bin\vite.js'
$Server="http://localhost:$BackendPort"
$Site="http://localhost:$FrontendPort"

function Get-Listener([int]$port) {
  foreach($line in netstat.exe -ano -p TCP){
    if($line -match "^\s*TCP\s+\S+:$port\s+\S+\s+LISTENING\s+(\d+)"){
      return [int]$Matches[1]
    }
  }
}
function Assert-FreePorts {
  foreach($port in @($BackendPort,$FrontendPort)){
    $owner=Get-Listener $port
    if($owner){
      $name=(Get-Process -Id $owner -ErrorAction SilentlyContinue).ProcessName
      throw "Port $port in use by $name PID $owner. Close the conflicting application manually."
    }
    if(PortOpen $port){throw "Port $port occupied, owner unavailable."}
  }
}
function Get-Entries {
  if(Test-Path -LiteralPath $Info){
    $record=Get-Content -LiteralPath $Info -Raw | ConvertFrom-Json
    if($record.project -ne $Project){throw 'Foreign runtime record. Refusing to stop processes.'}
    $record.processes
  }
}
function Get-OwnedProcess($entry) {
  $proc=Get-Process -Id ([int]$entry.pid) -ErrorAction SilentlyContinue
  if(!$proc -or $proc.StartTime.ToUniversalTime().ToString('o') -ne $entry.created){return}
  $proc.Handle | Out-Null
  $line=Get-LocalCommand $proc
  if(!$line){throw "Preserved PID $($entry.pid). Cannot read its command line."}
  $match=$false
  if($entry.kind -eq 'backend'){
    $match=$proc.ProcessName -eq 'java' -and $entry.path -eq $Jar -and
      $line.Contains('-jar "'+$Jar+'"') -and $line.Contains("--server.port=$BackendPort") -and
      $line.Contains('--spring.profiles.active=local')
  } elseif($entry.kind -eq 'frontend'){
    $match=$proc.ProcessName -eq 'node' -and $entry.path -eq $Vite -and
      $line.Contains('"'+$Vite+'"') -and $line.Contains("--port $FrontendPort --strictPort")
  }
  if(!$match){throw "Preserved PID $($entry.pid). Cannot confirm project command line."}
  return $proc
}
function Get-StopCandidates {
  $seen=@{}
  foreach($entry in Get-Entries){
    $seen[[int]$entry.pid]=$true
    $entry
  }
  # Recover an interrupted write only for an exact direct launcher command.
  foreach($kind in 'backend','frontend'){
    if($kind -eq 'backend'){
      $port=$BackendPort
      $name='java'
      $marker=$Jar
      $tail=' -Xms64m -Xmx384m -XX:ActiveProcessorCount=2 -jar "'+$Jar+'" --server.port='+$port+' --spring.profiles.active=local'
    } else {
      $port=$FrontendPort
      $name='node'
      $marker=$Vite
      $tail=' "'+$Vite+'" --host 127.0.0.1 --port '+$port+' --strictPort'
    }
    $owner=Get-Listener $port
    if(!$owner -or $seen.ContainsKey([int]$owner)){continue}
    $proc=Get-Process -Id $owner -ErrorAction SilentlyContinue
    if(!$proc -or $proc.ProcessName -ne $name){continue}
    try {
      $line=Get-LocalCommand $proc
      $expected='"'+$proc.Path+'"'+$tail
      if(!$line -or $line.Trim() -cne $expected){continue}
      $created=$proc.StartTime.ToUniversalTime().ToString('o')
      if(!$created){continue}
      [pscustomobject]@{kind=$kind;pid=$owner;created=$created;path=$marker}
    } catch {
      Write-Warning "PID $owner preserved because ownership could not be established"
    }
  }
}
function StopProjectProcesses {
  foreach($entry in @(Get-StopCandidates | Sort-Object kind -Descending)){
    $proc=Get-OwnedProcess $entry
    if(!$proc){continue}
    $signal=Join-Path $Runtime "$($entry.kind)-$($entry.pid).stop"
    Set-Content -LiteralPath $signal -Value 'stop'
    if(!$proc.WaitForExit(15000)){
      $live=Get-OwnedProcess $entry
      if($live){
        Write-Warning "Grace period expired for $($entry.kind) PID $($entry.pid)"
        $live.Kill()
        if(!$live.WaitForExit(5000)){throw "Failed to stop PID $($entry.pid)"}
      }
    }
    Remove-Item -LiteralPath $signal -ErrorAction SilentlyContinue
    Write-Host "Stopped $($entry.kind) PID $($entry.pid)"
  }
  foreach($file in 'process-info.json','backend.pid','frontend.pid','backend-port.txt','frontend-port.txt'){
    Remove-Item -LiteralPath (Join-Path $Runtime $file) -ErrorAction SilentlyContinue
  }
}
function Protect-Text([string]$line){
  foreach($key in 'DB_PASSWORD','TEST_DB_PASSWORD','JWT_SECRET','WEBHOOK_MASTER_KEY','DEMO_PASSWORD','ADMIN_PASSWORD','PGPASSWORD'){
    $value=[Environment]::GetEnvironmentVariable($key)
    if($value){$line=$line.Replace($value,'[redacted]')}
  }
  if($line -match '(?i)(authorization:|bearer |password\s*[=:]|secret\s*[=:]|token\s*[=:]|eyJ[\w-]+\.)'){return '[redacted sensitive line]'}
  return $line
}
function Show-Logs($kind) {
  foreach($stream in 'err','out'){
    $file=Join-Path $LogDir "$kind.$stream.log"
    if(Test-Path $file){
      Get-Content $file -Tail 100 | ForEach-Object {Write-Host (Protect-Text $_)}
    }
  }
}
function Start-Component($kind,$exe,$arguments,$directory,$marker,$port){
  $command='"'+$exe+'" '+($arguments -join ' ')
  $script:LastLaunch=$command
  Write-Host $command
  $proc=Start-Process -FilePath $exe -ArgumentList $arguments -WorkingDirectory $directory -WindowStyle Hidden -PassThru `
    -RedirectStandardOutput "$LogDir\$kind.out.log" -RedirectStandardError "$LogDir\$kind.err.log"
  try {
    if($proc.HasExited){throw "$kind exited code=$($proc.ExitCode) command=$command"}
    $proc.Handle | Out-Null
    $entry=[pscustomobject]@{kind=$kind;pid=$proc.Id;created=$proc.StartTime.ToUniversalTime().ToString('o');path=$marker;launcher=$PID}
    $entries=@(Get-Entries)+$entry
    @{project=$Project;processes=$entries} | ConvertTo-Json -Depth 4 | Set-Content $Info -Encoding UTF8
    Set-Content "$Runtime\$kind.pid" $proc.Id
    Set-Content "$Runtime\$kind-port.txt" $port
    Write-Host "$kind PID $($proc.Id) port $port"
    return $proc
  } catch {
    if(!$proc.HasExited){$proc.Kill()}
    Show-Logs $kind
    throw
  }
}
function StartBackend {
  Add-Type -AssemblyName System.IO.Compression.FileSystem
  if(!(Test-Path $Jar)){throw "Missing $Jar. Run fix-maven-and-build.bat"}
  $zip=[IO.Compression.ZipFile]::OpenRead($Jar)
  try {
    $reader=[IO.StreamReader]::new($zip.GetEntry('META-INF/MANIFEST.MF').Open())
    try {$manifest=$reader.ReadToEnd()} finally {$reader.Dispose()}
    if($manifest -notmatch 'Main-Class: org.springframework.boot.loader.launch.JarLauncher' -or
       $manifest -notmatch 'Start-Class: com.rutvik.\w+.local.LocalApplication'){throw "Invalid boot JAR $Jar"}
  } finally {$zip.Dispose()}
  $env:SERVER_PORT="$BackendPort"
  $env:LOCAL_CORS_ORIGIN=$Site
  $env:LOCAL_SHUTDOWN_DIR=$Runtime
  $env:SPRING_PROFILES_ACTIVE='local'
  $env:VITE_API_BASE_URL=$Server
  $options=@('-Xms64m','-Xmx384m','-XX:ActiveProcessorCount=2','-jar',('"'+$Jar+'"'),"--server.port=$BackendPort",'--spring.profiles.active=local')
  if(!$env:JAVA_HOME){throw 'Set JAVA_HOME to the JDK 21 installation'}
  $java=Join-Path $env:JAVA_HOME 'bin\java.exe'
  if(!(Test-Path $java)){throw 'Missing JAVA_HOME\bin\java.exe'}
  $script:JavaProcess=Start-Component backend $java $options $Backend $Jar $BackendPort
}
function Confirm-Http($url){
  $response=Invoke-WebRequest -Uri ($url.Replace('localhost','127.0.0.1')) -UseBasicParsing -TimeoutSec 5
  if($response.StatusCode -ne 200){throw "$url HTTP $($response.StatusCode)"}
  if($url.EndsWith('/health')){
    $body=$response.Content
    if($body -is [byte[]]){$body=[Text.Encoding]::UTF8.GetString($body)}
    if(($body|ConvertFrom-Json).status -ne 'UP'){throw "$url unhealthy"}
  }
  Write-Host "HTTP 200 $url"
}
function Wait-Ready($proc,$kind,$url,$seconds){
  $timer=[Diagnostics.Stopwatch]::StartNew()
  $problem='No response'
  while($timer.Elapsed.TotalSeconds -lt $seconds){
    if($proc.HasExited){break}
    try {
      Confirm-Http $url
      if((Get-Listener ([uri]$url).Port) -eq $proc.Id){return}
      $problem='HTTP listener does not belong to launcher'
    } catch {$problem=$_.Exception.Message}
    $remaining=[int](1000*$seconds-$timer.ElapsedMilliseconds)
    if($remaining -le 0 -or $proc.WaitForExit([Math]::Min(2000,$remaining))){break}
  }
  Show-Logs $kind
  if($proc.HasExited){
    $reason=Get-Content "$LogDir\$kind.*.log" -Tail 100 -ErrorAction SilentlyContinue |
      Select-String 'Caused by:|Exception:|Error:|Failed to|APPLICATION FAILED' | Select-Object -Last 1
    if($reason){$problem=Protect-Text $reason.Line}
    throw "$kind exited code=$($proc.ExitCode) before readiness at $url. $problem Command $LastLaunch"
  }
  throw "$kind timeout at $url. $problem"
}
function WaitHealth {
  Wait-Ready $JavaProcess backend "$Server/actuator/health" 120
}
function Confirm-Startup {
  foreach($url in "$Server/actuator/health","$Server/v3/api-docs","$Server/swagger-ui/index.html","$Site/","$Site/actuator/health"){
    Confirm-Http $url
  }
  $headers=@{Origin=$Site;'Access-Control-Request-Method'='POST';'Access-Control-Request-Headers'='content-type,authorization'}
  $cors=Invoke-WebRequest "$Server/api/v1/auth/login" -UseBasicParsing -Method Options -Headers $headers -TimeoutSec 5
  if($cors.Headers['Access-Control-Allow-Origin'] -ne $Site){throw "CORS did not allow $Site"}
}
function StartLocal {
  EnvFile
  Check
  if($Action -eq 'restart'){StopProjectProcesses}
  Assert-FreePorts
  Assert-LocalDatabase
  if(!(Test-Path $Vite)){throw 'Vite missing. Run install-dependencies.bat'}
  try {
    StartBackend
    WaitHealth
    $options=@(('"'+$Vite+'"'),'--host','127.0.0.1','--port',"$FrontendPort",'--strictPort')
    $removed=@{}
    try {
      foreach($key in 'DB_PASSWORD','TEST_DB_PASSWORD','JWT_SECRET','WEBHOOK_MASTER_KEY','DEMO_PASSWORD','ADMIN_PASSWORD','PGPASSWORD'){
        $removed[$key]=[Environment]::GetEnvironmentVariable($key)
        [Environment]::SetEnvironmentVariable($key,$null,'Process')
      }
      $node=Start-Component frontend node.exe $options "$Project\frontend" $Vite $FrontendPort
    } finally {
      foreach($key in $removed.Keys){[Environment]::SetEnvironmentVariable($key,$removed[$key],'Process')}
    }
    Wait-Ready $node frontend "$Site/" 45
    Confirm-Startup
    if($env:LOCAL_NO_BROWSER -ne '1' -and $Action -in 'start','restart'){
      try {Start-Process $Site} catch {Write-Warning "Open $Site manually"}
    }
  } catch {
    StopProjectProcesses
    throw
  }
}
function Test-LocalApi {
   $base="http://127.0.0.1:$BackendPort/api/v1"
   $email='customer1@payment.local'
   if(!$env:DEMO_PASSWORD -or $env:LOCAL_DEMO_SEED -ne 'true'){
     $email=Read-Host 'Existing local customer email'
     $pw=Read-Host 'Customer login password' -AsSecureString
     $password=[Net.NetworkCredential]::new('',$pw).Password
   } else {$password=$env:DEMO_PASSWORD}
   $body=@{email=$email;password=$password} | ConvertTo-Json -Compress
   $auth=Invoke-RestMethod -Uri "$base/auth/login" -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 10
   if(!$auth.accessToken -or !$auth.refreshToken){throw 'Missing authentication response'}
   $headers=@{Authorization="Bearer $($auth.accessToken)"}
   try {
     $me=Invoke-RestMethod -Uri "$base/auth/me" -Headers $headers -TimeoutSec 8
     if($me.email -ne $email -or $me.role -ne 'CUSTOMER'){throw 'Expected customer identity'}
     $profile=Invoke-RestMethod -Uri "$base/users/$($me.id)" -Headers $headers -TimeoutSec 8
     if($profile.id -ne $me.id){throw 'Profile identifier mismatch'}
     foreach($route in @('admin/queue','users/00000000-0000-0000-0000-000000000000')){
       try {
         Invoke-RestMethod -Uri "$base/$route" -Headers $headers -TimeoutSec 8 | Out-Null
         throw "Expected forbidden response from $route"
       } catch {
         if(!$_.Exception.Response -or [int]$_.Exception.Response.StatusCode -ne 403){throw}
       }
     }
     if($env:LOCAL_DEMO_SEED -eq 'true'){
       $wallet=Invoke-RestMethod -Uri "$base/wallets?ownerId=$($me.id)" -Headers $headers -Method Post -TimeoutSec 8
       $result=Invoke-RestMethod -Uri "$base/wallets/$($wallet.id)/reconciliation" -Headers $headers -TimeoutSec 8
       if(!$result.reconciled){throw 'Wallet ledger mismatch'}
     }
   } finally {
     $logout=@{refreshToken=$auth.refreshToken} | ConvertTo-Json -Compress
     Invoke-RestMethod -Uri "$base/auth/logout" -Method Post -Headers $headers -ContentType 'application/json' -Body $logout -TimeoutSec 8 | Out-Null
   }
 }

function Test-Syntax {
  $files=@(Get-ChildItem $Project -File -Filter *.ps1)
  $files+=@(Get-ChildItem "$Project\scripts" -Recurse -File -Filter *.ps1)
  foreach($file in $files){
    $errors=$null
    $tokens=$null
    [void][System.Management.Automation.Language.Parser]::ParseFile($file.FullName,[ref]$tokens,[ref]$errors)
    if($errors){throw "$file $errors"}
  }
  Write-Host "Parsed $($files.Count) scripts"
}
function Show-Status {
  foreach($port in $BackendPort,$FrontendPort,5435){
    $owner=Get-Listener $port
    if($owner){
      $name=(Get-Process -Id $owner -ErrorAction SilentlyContinue).ProcessName
      Write-Host "Port $port listener $name PID $owner"
    } else {Write-Host "Port $port free"}
  }
  foreach($entry in Get-Entries){
    Write-Host "$($entry.kind) owned=$([bool](Get-OwnedProcess $entry))"
  }
}
function Invoke-Step($label,[scriptblock]$task){
  try {
    & $task | Out-Host
    $line="$(Get-Date -Format s) PASS exit=0 $label"
  } catch {
    $line="$(Get-Date -Format s) FAIL exit=1 $label $(Protect-Text $_.Exception.Message)"
    $script:failed=$true
  }
  Add-Content $Report $line
  Write-Host $line
}
function Invoke-Verification {
  $script:failed=$false
  $script:backendRun=$null
  $script:Report="$Project\reports\local-verification-report.txt"
  if($Action -eq 'test'){$script:Report="$Project\reports\test-summary.txt"}
  if($Action -eq 'probe'){$script:Report="$Project\reports\startup-verification-report.txt"}
  Set-Content $Report "$(Get-Date -Format s) $Action $Server $Site"
  Invoke-Step 'Prerequisites' {Check}
  Invoke-Step 'PowerShell syntax' {Test-Syntax}
  Invoke-Step 'Listeners' {Show-Status}
  if($Action -in 'complete','verify'){
    Invoke-Step 'Fixed ports' {
      StopProjectProcesses
      Assert-FreePorts
    }
  }
  Invoke-Step 'PostgreSQL' {
    EnvFile
    Assert-LocalDatabase
    Assert-LocalDatabase -TestOnly
  }
  if($Action -ne 'probe'){
    Invoke-Step 'Backend clean verify' {
      EnvFile
      Assert-LocalDatabase -TestOnly
      StopProjectProcesses
      $script:backendRun=Get-Date
      Invoke-BackendMaven -pl local-backend -am clean verify | ForEach-Object {
        $safe=Protect-Text $_
        if($safe -match '^\[ERROR\]|BUILD (SUCCESS|FAILURE)|Tests run:'){Add-Content $Report $safe}
        Write-Host $safe
      }
    }
    Invoke-Step 'Frontend build' {
      & npm.cmd run build --prefix "$Project\frontend"
      if($LASTEXITCODE){throw "npm build exit=$LASTEXITCODE"}
    }
    if($Action -ne 'test'){
      Invoke-Step 'Launch' {StartLocal}
    }
    foreach($taskName in 'lint','test'){
      Invoke-Step "Frontend $taskName" {
        & npm.cmd run $taskName --prefix "$Project\frontend" | ForEach-Object {
          $clean=$_ -replace '\x1b\[[0-9;]*m',''
          if($clean -match '^\s*(Tests|Test Files)\s+\d+'){Add-Content $Report (Protect-Text $clean)}
          Write-Host (Protect-Text $clean)
        }
        if($LASTEXITCODE){throw "npm $taskName exit=$LASTEXITCODE"}
      }
    }
    foreach($suite in Get-ChildItem "$Backend\local-backend\target\surefire-reports\TEST-*.xml" -ErrorAction SilentlyContinue){
      if(!$backendRun -or $suite.LastWriteTime -lt $backendRun){continue}
      $s=([xml](Get-Content $suite.FullName -Raw)).testsuite
      Add-Content $Report "$($s.name) tests=$($s.tests) failures=$($s.failures) errors=$($s.errors) skipped=$($s.skipped)"
    }
    Add-Content $Report "$(Get-Date -Format s) build and tests exit=$([int]$failed)"
    if($Action -ne 'test'){Copy-Item $Report "$Project\reports\test-summary.txt"}
  }
  if($Action -ne 'test'){
    Invoke-Step 'Health, Swagger, Vite, proxy and CORS' {Confirm-Startup}
    Invoke-Step 'Database inventory' {
      EnvFile
      $previous=$env:PGPASSWORD
      try {
        $env:PGPASSWORD=$env:DB_PASSWORD
        & (PsqlPath) -X -w -v ON_ERROR_STOP=1 -h localhost -p 5435 -U $Role -d $Database -A -f "$Project\database\verify-local.sql" |
          ForEach-Object {Add-Content $Report (Protect-Text $_)}
        if($LASTEXITCODE){throw "Database audit exit=$LASTEXITCODE"}
      } finally {$env:PGPASSWORD=$previous}
    }
    Invoke-Step 'Login, permissions, business smoke, logout' {
      EnvFile
      Test-LocalApi
    }
  }
  Add-Content $Report "$(Get-Date -Format s) overall exit=$([int]$failed)"
  if($Action -in 'complete','verify'){Copy-Item $Report "$Project\reports\startup-verification-report.txt"}
  if($failed){throw "Verification failed. See $Report"}
}
$lock=$null
try {
  foreach($port in $BackendPort,$FrontendPort){
    if($port -isnot [int] -or $port -lt 1 -or $port -gt 65535){throw 'Invalid fixed port'}
  }
  New-Item -ItemType Directory -Force -Path $Runtime,$LogDir,"$Project\reports" | Out-Null
  if($Action -notin 'status','ports','check'){
    try {$lock=[IO.File]::Open($LockPath,'OpenOrCreate','ReadWrite','None')}
    catch {throw 'Another project operation holds the launcher lock'}
  }
  switch($Action){
    'database' {Setup}
    'setup' {Setup}
    'install' {Install-LocalDependencies}
    'check' {Check}
    'build' {
      EnvFile
      Assert-LocalDatabase -TestOnly
      StopProjectProcesses
      Invoke-BackendMaven -pl local-backend -am clean verify
      Invoke-BackendMaven clean verify
    }
    'start' {StartLocal}
    'restart' {StartLocal}
    'stop' {StopProjectProcesses}
    'cleanup' {StopProjectProcesses}
    'ports' {Show-Status}
    'status' {
      Show-Status
      try {Confirm-Http "$Server/actuator/health"} catch {Write-Host 'Health unavailable'}
    }
    'performance' {
      Check
      EnvFile
      Assert-LocalDatabase -TestOnly
      Invoke-BackendMaven -pl local-backend '-Dlocal.load=true' verify
      $env:PGPASSWORD=$env:TEST_DB_PASSWORD
      & (PsqlPath) -X -w -v ON_ERROR_STOP=1 -h localhost -p 5435 -U $TestRole -d $TestDatabase -f "$Project\database\06-performance-queries.sql"
      if($LASTEXITCODE){throw 'Performance query failed'}
    }
    default {Invoke-Verification}
  }
} catch {
  Write-Host (Protect-Text "$($_.Exception.Message) at line $($_.InvocationInfo.ScriptLineNumber)")
  exit 1
} finally {
  if($lock){$lock.Dispose()}
}
exit 0
