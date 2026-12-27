param(
 [string]$Users='1,5,10',
 [ValidateRange(1,500)][int]$MaxConcurrency=10,
 [ValidateRange(1,2000)][int]$Requests=10,
 [ValidateSet(1000,10000,100000)][int]$Dataset=1000,
 [ValidateRange(1,5)][int]$Rounds=2,
 [ValidateRange(1,300)][int]$Duration=60,
 [ValidateRange(0,60)][int]$Warmup=2,
 [ValidateRange(0,30)][int]$Ramp=0,
 [ValidateRange(2,120)][int]$Timeout=30,
 [ValidateRange(0,100)][int]$ErrorThreshold=0,
 [ValidateRange(100,5000)][int]$Poll=1500,
 [ValidateRange(0,3000)][int]$ReceiverDelay=0,
 [ValidateRange(0,2)][int]$ReceiverFailures=0,
 [ValidateSet('Opposite','Shared')][string]$Mode='Opposite',
 [switch]$Recovery,
 [switch]$AllowHeavy
)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if($Users -notmatch '^(1|5|10|25|50|100|250|500)(,(1|5|10|25|50|100|250|500))*$'){throw 'Invalid levels'}
$levels=$Users.Split(',')
if($levels.Count -gt 8 -or $Ramp -ge $Duration){throw 'Invalid workload'}
foreach($level in $levels){if([int]$level -gt $MaxConcurrency -or [int]$level -gt $Requests){throw 'Concurrency exceeds budget'}}
if(!$AllowHeavy -and ($MaxConcurrency -gt 10 -or $Dataset -gt 1000 -or $Requests*$Rounds*$levels.Count -gt 120)){throw 'Use -AllowHeavy for larger workloads'}
if($Requests*$Rounds*$levels.Count -gt 4000){throw 'Session budget exceeded'}
$env:BENCH_RECOVERY=[int]$Recovery.IsPresent
$env:BENCH_USERS=$Users
$env:BENCH_MAX=$MaxConcurrency
$env:BENCH_DATA=$Dataset
$env:BENCH_ROUNDS=$Rounds
$env:BENCH_REQUESTS=$Requests
$env:BENCH_WARMUP=$Warmup
$env:BENCH_DURATION=$Duration
$env:BENCH_RAMP=$Ramp
$env:BENCH_TIMEOUT=$Timeout
$env:BENCH_POLL=$Poll
$env:BENCH_MODE=$Mode
$env:BENCH_ERROR=$ErrorThreshold
$env:BENCH_DELAY=$ReceiverDelay
$env:BENCH_FAILURES=$ReceiverFailures
$env:BENCH_OUTPUT=(New-Item -ItemType Directory -Path ("target\performance-"+[guid]::NewGuid().ToString('N'))).FullName
Get-ChildItem Env:BENCH_* | Where-Object Name -match '^BENCH_(USERS|MAX|DATA|ROUNDS|REQUESTS|WARMUP|DURATION|RAMP|TIMEOUT|POLL|MODE|ERROR|DELAY|FAILURES|RECOVERY)$' | Select-Object Name,Value | ConvertTo-Json | Set-Content "$env:BENCH_OUTPUT\config.json" -Encoding UTF8
Write-Host "Results $env:BENCH_OUTPUT"
& powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1 -Benchmark
if($LASTEXITCODE){throw 'Benchmark failed'}
& .\generate-performance-report.ps1 -Directory $env:BENCH_OUTPUT
