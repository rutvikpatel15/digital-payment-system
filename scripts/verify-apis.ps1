& (Join-Path $PSScriptRoot 'common.ps1') -Action 'verify-apis'
if (-not $?) { exit 1 }
if ($LASTEXITCODE -ne 0) { exit 1 }
exit 0
