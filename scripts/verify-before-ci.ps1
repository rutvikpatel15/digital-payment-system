[CmdletBinding()]
param(
    [ValidateRange(90,100)][int]$BackendMinimum=90,
    [ValidateRange(90,100)][int]$SdkMinimum=90
)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
$start=[DateTime]::UtcNow.AddSeconds(-2)
$dest='target/quality'
New-Item -ItemType Directory -Force $dest | Out-Null
$summary=New-Object 'System.Collections.Generic.List[string]'
$summary.Add('## Isolated verification')
$checks=[ordered]@{}
foreach($label in 'Java 21','Maven','Node and npm','Git whitespace','Documentation and credential scan','PowerShell and BAT syntax','Dispatch guard tests','npm ci','Maven backend and SDK verification','Compilation and SDK JAR','PostgreSQL migrations','Backend unit tests','Database and concurrency','Payment and rollback','Webhook integration','Architecture','SDK mock and live integration','Workflow and configuration YAML','JaCoCo quality gates','Spring consumer and OpenAPI','TypeScript lint','React tests','Production bundle'){
    $checks[$label]='NOT RUN'
}
function Invoke-Check([string]$Label,[scriptblock]$Block){
    $checks[$Label]='FAIL'
    Write-Host "Checking $Label"
    & $Block
    $checks[$Label]='PASS'
}
function Assert-Exit([string]$Task){
    if($LASTEXITCODE -ne 0){throw "$Task returned $LASTEXITCODE"}
}
function Invoke-Fixture([string]$Log,[string[]]$Options){
    # Keep native Maven warnings off the Windows PowerShell error stream.
    $arguments=@('-NoProfile','-ExecutionPolicy','Bypass','-File','.\scripts\verify-isolated.ps1') + $Options
    $child=Start-Process powershell.exe -ArgumentList $arguments -WindowStyle Hidden -PassThru -RedirectStandardOutput $Log -RedirectStandardError "$Log.stderr.log"
    # PS 5.1 needs an open process handle to read ExitCode after termination.
    $null=$child.Handle
    $child.WaitForExit()
    if($child.ExitCode -ne 0){throw "Fixture exit $($child.ExitCode). Inspect $Log and $Log.stderr.log"}
}
function Require-File([string]$File){
    $item=Get-Item -LiteralPath $File
    if(!$item.Length -or $item.LastWriteTimeUtc -lt $start){throw "Stale or empty $File"}
}
function Read-Suite($file){
    $s=([xml][IO.File]::ReadAllText($file.FullName)).testsuite
    $failed=[int]$s.failures+[int]$s.errors
    [pscustomobject]@{Suite=$s.name;Passed=([int]$s.tests-$failed-[int]$s.skipped);Failed=$failed;Skipped=[int]$s.skipped}
}
function Require-Suite($Name,$Minimum){
    $suite=@($results | Where-Object Suite -like "*.$Name")
    if($suite.Count -ne 1 -or $suite[0].Passed -lt $Minimum){throw "Missing tests in $Name"}
}
function Add-Coverage($Name,$Report,$Minimum){
    $row="| $Name |"
    foreach($type in 'LINE','BRANCH','METHOD','CLASS'){
        $counter=$Report.counter | Where-Object type -eq $type
        $count=[int]$counter.covered
        $total=$count+[int]$counter.missed
        if(!$total){$row+=' n/a |';continue}
        $row+=" $count/$total ($([math]::Round(100*$count/$total,2))%) |"
    }
    $summary.Add($row)
    $line=$Report.counter | Where-Object type -eq LINE
    if(!$line -or !$line.covered -or [int]$line.covered*100 -lt $Minimum*([int]$line.covered+[int]$line.missed)){throw "$Name below $Minimum%"}
}
try{
    Invoke-Check 'Java 21' {
        if((& "$env:JAVA_HOME\bin\javac.exe" -version) -notmatch '^javac 21\.' -or (& javac -version) -notmatch '^javac 21\.'){throw 'Set JAVA_HOME and PATH to JDK 21'}
    }
    Invoke-Check 'Maven' {
        $version=(& mvn.cmd -version) -join ' '
        Assert-Exit Maven
        if($version -notmatch 'Apache Maven 3\.9\.' -or $version -notmatch 'Java version: 21\.'){throw 'Use Maven 3.9.x with Java 21'}
    }
    Invoke-Check 'Node and npm' {
        if((node -v) -notmatch '^v24\.'){throw 'Use Node 24'}
        npm.cmd --version
        Assert-Exit npm
    }
    Invoke-Check 'Git whitespace' {
        git diff --check
        Assert-Exit working
        git diff --cached --check
        Assert-Exit index
        git show --check --format= HEAD
        Assert-Exit commit
    }
    Invoke-Check 'Documentation and credential scan' {
        node scripts/check-repository.cjs
        Assert-Exit repository
    }
    Invoke-Check 'PowerShell and BAT syntax' {
        foreach($file in Get-ChildItem scripts/*.ps1){
            $errors=$null
            [void][System.Management.Automation.Language.Parser]::ParseFile($file.FullName,[ref]$null,[ref]$errors)
            if($errors){throw "PowerShell syntax in $file"}
        }
        foreach($name in 'verify-before-ci','run-ci'){
            $bat=Get-Content "$name.bat" -Raw
            if(!$bat.Contains("scripts\$name.ps1") -or !$bat.Contains('exit /b %result%')){throw "Invalid $name.bat"}
        }
    }
    Invoke-Check 'Dispatch guard tests' {
        & "$PSScriptRoot/test-dispatch.ps1"
    }
    Invoke-Check 'npm ci' {
        npm.cmd --prefix frontend ci --prefer-offline --no-audit --no-fund
        Assert-Exit npm
    }
    Invoke-Check 'Maven backend and SDK verification' {
        Invoke-Fixture 'target/isolated-ci.log' @()
    }
    $results=@(Get-ChildItem backend/*/target/surefire-reports/TEST-*.xml,backend/services/*/target/surefire-reports/TEST-*.xml,payment-sdk-java/target/surefire-reports/TEST-*.xml | Where-Object {$_.LastWriteTimeUtc -ge $start} | ForEach-Object {Read-Suite $_})
    $results | Export-Csv "$dest/tests.csv" -NoTypeInformation
    $passed=($results|Measure-Object Passed -Sum).Sum
    $bad=($results|Measure-Object Failed -Sum).Sum
    $skip=($results|Measure-Object Skipped -Sum).Sum
    $summary.Add("Java with SDK: $passed passed, $bad failed, $skip skipped")
    Invoke-Check 'Compilation and SDK JAR' {
        # Incremental Maven builds can reuse a valid JAR. Test and coverage reports must be fresh.
        foreach($file in 'backend/local-backend/target/local-backend-1.0.0.jar','payment-sdk-java/target/payment-sdk-java-0.1.0-SNAPSHOT.jar'){
            $entries=jar tf $file
            Assert-Exit jar
            if(!($entries -match '(LocalApplication|PaymentClient)\.class$')){throw "Missing application classes in $file"}
        }
        $warnings=@(Select-String -Path target/isolated-ci.log -Pattern '\[WARNING\].*\.java:').Count
        $summary.Add("Compiler warning lines: $warnings")
    }
    Invoke-Check 'PostgreSQL migrations' {
        foreach($mark in 'Verified isolated PostgreSQL 18','digital_payment_test_db applied migrations','wallet_fixture applied migrations'){
            if(!(Select-String -SimpleMatch $mark -Path target/isolated-ci.log -Quiet)){throw "Missing $mark"}
        }
    }
    Invoke-Check 'Backend unit tests' {
        if($bad -or $skip -or $passed -lt 144){throw 'Missing, failed or skipped Java tests'}
        Require-Suite MoneyPolicyTest 5
        Require-Suite PaymentPolicyTest 2
    }
    Invoke-Check 'Database and concurrency' {Require-Suite ConcurrentTransferIntegrationTest 3; Require-Suite OutboxRecoveryTest 1}
    Invoke-Check 'Payment and rollback' {Require-Suite PostingIntegrationTest 21; Require-Suite WalletLocalIntegrationTest 16}
    Invoke-Check 'Webhook integration' {Require-Suite WebhookIntegrationTest 13; Require-Suite WebhookWorkerTest 3}
    Invoke-Check 'Architecture' {Require-Suite ArchitectureTest 6; Require-Suite SdkArchitectureTest 1}
    Invoke-Check 'SDK mock and live integration' {Require-Suite PaymentClientTest 10; Require-Suite LivePaymentTest 6; Require-Suite WebhookVerifierTest 3}
    Invoke-Check 'Workflow and configuration YAML' {
        $jar=(Resolve-Path backend/local-backend/target/local-backend-1.0.0.jar).Path
        $lib=jar tf $jar | Where-Object {$_ -match '^BOOT-INF/lib/snakeyaml-[\d.]+\.jar$'}
        if(!$lib){throw 'Missing SnakeYAML in application JAR'}
        Push-Location target
        try {jar xf $jar $lib; Assert-Exit extract} finally {Pop-Location}
        java -cp "target/$lib" scripts/CheckYaml.java
        Assert-Exit YAML
    }
    Invoke-Check 'JaCoCo quality gates' {
        $summary.Add('')
        $summary.Add('| Scope | Lines | Branches | Methods | Classes |')
        $summary.Add('|---|---|---|---|---|')
        foreach($folder in 'backend/coverage-report/target/site/jacoco-aggregate','payment-sdk-java/target/site/jacoco'){
            Require-File "$folder/index.html"
            Require-File "$folder/jacoco.xml"
            $report=([xml](Get-Content "$folder/jacoco.xml" -Raw)).report
            if($folder.StartsWith('backend')){
                Add-Coverage Backend $report $BackendMinimum
                foreach($module in $report.group){Add-Coverage $module.name $module 0}
            }else{Add-Coverage SDK $report $SdkMinimum}
        }
    }
    Invoke-Check 'Spring consumer and OpenAPI' {
        $exampleStart=[datetime]::UtcNow.AddSeconds(-2)
        Invoke-Fixture 'target/examples-ci.log' @('-Demo','-Smoke','-Examples')
        $example=Get-Item backend/local-backend/target/surefire-reports/TEST-example.ConsumerCheck.xml
        $s=Read-Suite $example
        if($example.LastWriteTimeUtc -lt $exampleStart -or $s.Passed -lt 3 -or $s.Failed -or $s.Skipped){throw 'Consumer checks incomplete'}
        $summary.Add("")
        $summary.Add("Additional Spring checks: $($s.Passed) passed, 0 failed, 0 skipped")
    }
    Invoke-Check 'TypeScript lint' {
        npm.cmd --prefix frontend run lint
        Assert-Exit TypeScript
    }
    Invoke-Check 'React tests' {
        npm.cmd --prefix frontend run test -- --reporter=json --outputFile=../target/react-ci.json
        Assert-Exit Vitest
        Require-File target/react-ci.json
        $react=Get-Content target/react-ci.json -Raw | ConvertFrom-Json
        $summary.Add("React: $($react.numPassedTests) passed, $($react.numFailedTests) failed, $($react.numPendingTests) skipped")
        if(!$react.success -or $react.numPassedTests -lt 42 -or $react.numPassedTests -ne $react.numTotalTests){throw 'Incomplete React tests'}
    }
    Invoke-Check 'Production bundle' {
        npm.cmd --prefix frontend run build
        Assert-Exit build
        Require-File frontend/dist/index.html
        $bytes=(Get-ChildItem frontend/dist/assets/*.js | Measure-Object Length -Sum).Sum
        if(!$bytes){throw 'Missing JavaScript bundle'}
        $summary.Add("JavaScript bundle: $bytes bytes")
    }
} catch {
    Write-Host "Verification failed: $($_.Exception.Message)"
    $failed=$true
} finally {
    $summary.Add('')
    foreach($key in $checks.Keys){$summary.Add("- $($checks[$key]) $key")}
    $summary | Set-Content "$dest/summary.md" -Encoding UTF8
    $summary | ForEach-Object {Write-Host $_}
    if($env:GITHUB_ACTIONS -eq 'true' -and $env:GITHUB_STEP_SUMMARY){$summary | Out-File $env:GITHUB_STEP_SUMMARY -Encoding utf8 -Append}
}
if($failed){exit 1}
exit 0
