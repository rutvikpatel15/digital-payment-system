param([ValidateSet('check-prerequisites','build','start','stop','test-all','health-check','verify-apis','generate-coverage')][string]$Action)
$ErrorActionPreference='Stop'
$project=Resolve-Path (Join-Path $PSScriptRoot '..')
$backend=Join-Path $project 'backend'
$frontend=Join-Path $project 'frontend'
function Run([string]$Name,[string[]]$Arguments,[string]$At) {
  Push-Location $At
  try {
    Write-Host "Running $Name $($Arguments -join ' ')"
    & $Name @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Name exited with code $LASTEXITCODE" }
  } finally { Pop-Location }
}
function Has([string]$Name) { return [bool](Get-Command $Name -ErrorAction SilentlyContinue) }
function MavenCommand { if (Has 'mvn') { return 'mvn' }; return (Join-Path $backend 'mvnw.cmd') }
function Check {
  $missing=@()
  foreach($name in @('java','javac','node','npm.cmd','docker')) {
    if (Has $name) { Write-Host "PASS: $name" } else { Write-Host "MISSING: $name"; $missing+=$name }
  }
  if ((Has 'mvn') -or (Test-Path (Join-Path $backend 'mvnw.cmd'))) { Write-Host 'PASS: Maven or Maven Wrapper' } else { $missing+='Maven'; Write-Host 'MISSING: Maven' }
  if ($missing.Count -gt 0) { throw "Missing prerequisites: $($missing -join ', ')" }
}
function Health {
  foreach($url in @('http://localhost:8080/actuator/health','http://localhost:5173')) {
    try { $response=Invoke-WebRequest -Uri $url -TimeoutSec 8; Write-Host "PASS: $url ($($response.StatusCode))" }
    catch { throw "FAIL: $url - $($_.Exception.Message)" }
  }
}
try {
 switch($Action) {
  'check-prerequisites' { Check }
  'build' { Run (MavenCommand) @('clean','verify') $backend; Run 'npm.cmd' @('install') $frontend; Run 'npm.cmd' @('run','build') $frontend }
  'start' { if (-not (Has 'docker')) { throw 'Docker is required to start the local stack' }; Run 'docker' @('compose','up','--build','-d') $project }
  'stop' { if (-not (Has 'docker')) { throw 'Docker is required to stop the local stack' }; Run 'docker' @('compose','down') $project }
  'test-all' {
    $failures=@()
    try { Run (MavenCommand) @('clean','verify') $backend } catch { Write-Host "FAIL: backend - $_"; $failures+="backend" }
    try {
      Run 'npm.cmd' @('install') $frontend
      Run 'npm.cmd' @('run','build') $frontend
      Run 'npm.cmd' @('run','lint') $frontend
      Run 'npm.cmd' @('run','test') $frontend
    } catch { Write-Host "FAIL: frontend - $_"; $failures+="frontend" }
    if ($failures.Count -gt 0) { throw "$($failures.Count) verification steps failed" }
    Write-Host 'All executable build and test steps passed. Runtime integration requires Docker and separate verification.'
  }
  'health-check' { Health }
  'verify-apis' { Health; Write-Host 'Health checks passed; business API assertions require seeded synthetic IDs.' }
  'generate-coverage' { Run (MavenCommand) @('clean','verify') $backend; Write-Host 'Inspect backend/services/*/target/site/jacoco/index.html and jacoco.xml.' }
 }
 exit 0
} catch { Write-Error $_; exit 1 }
