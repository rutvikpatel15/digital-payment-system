$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
if(!(Test-Path target/demo.active)){Write-Host 'No active demo.';exit 0}
$id=Get-Content target/demo.active -Raw
if($id -notmatch '^[a-f0-9]{32}$'){throw 'Invalid demo marker'}
$dir=(Resolve-Path "target/fixture-$id").Path
[IO.File]::WriteAllText("$dir\stop",'')
for($i=0;$i -lt 90;$i++){
    if(!(Test-Path target/demo.active) -and !(Test-Path "$dir\data")){Write-Host 'Demo cleaned up.';exit 0}
    Start-Sleep -Milliseconds 500
}
throw 'Shutdown timeout. Inspect the demo console and fixture logs.'
