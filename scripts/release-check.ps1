# Build evidence only. No package, tag or release APIs.
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
$summary=Get-Content target/quality/summary.md
if(!($summary -match '^- PASS Production bundle') -or ($summary -match '^- (FAIL|NOT RUN)')){throw 'Complete verification first'}
$out=New-Item -ItemType Directory -Force target/rehearsal
foreach($path in 'backend/local-backend/target/local-backend-1.0.0.jar','payment-sdk-java/target/payment-sdk-java-0.1.0-SNAPSHOT.jar'){
    $entries=jar tf $path
    if($LASTEXITCODE -or !($entries -match '(LocalApplication|PaymentClient)\.class$')){throw "Invalid archive $path"}
    Copy-Item -LiteralPath $path -Destination $out.FullName -Force
}
if(!(Test-Path frontend/dist/index.html)){throw 'Missing frontend build'}
Compress-Archive -Path frontend/dist/* -DestinationPath "$out/frontend.zip" -Force
$hashes=foreach($file in Get-ChildItem "$out/*.jar","$out/*.zip"){
    $hash=(Get-FileHash $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  $($file.Name)"
}
if($hashes.Count -ne 3){throw 'Expected exactly three artifacts'}
$hashes | Set-Content "$out/SHA256SUMS" -Encoding ascii
$hashes
