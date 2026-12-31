# Local evidence only. Run verify-before-ci.bat first, as in the release workflow.
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
Add-Type -AssemblyName System.IO.Compression,System.IO.Compression.FileSystem
$report=Get-Item target/quality/summary.md
$summary=Get-Content $report.FullName
if(@($summary -match '^- PASS ').Count -lt 23 -or ($summary -match '^- (FAIL|NOT RUN)') -or
   !($summary -match '^- PASS Production bundle')){throw 'Complete verification first'}
$inputs=git ls-files -co --exclude-standard -- backend payment-sdk-java frontend | ForEach-Object {Get-Item -LiteralPath $_} | Where-Object {
    $_.FullName -notmatch '\\(node_modules|target|dist|coverage)\\' -and
    $_.Name -match '\.(java|tsx?|css|html|sql|yaml|yml|properties)$|^pom.xml$|^package(-lock)?.json$'
}
if($inputs | Where-Object LastWriteTimeUtc -gt $report.LastWriteTimeUtc){throw 'Sources changed. Repeat verification'}
if($env:VITE_API_BASE_URL -or $env:VITE_MODE -or (Get-ChildItem frontend -Force -Filter '.env*' | Where-Object Name -ne '.env.example')){throw 'Build with default local frontend settings'}
$version=([xml](Get-Content payment-sdk-java/pom.xml -Raw)).project.version
$app=([xml](Get-Content backend/pom.xml -Raw)).project.version
$web=(Get-Content frontend/package.json -Raw|ConvertFrom-Json).version
if($version -ne '0.1.0-SNAPSHOT' -or $app -ne '1.0.0' -or $web -ne $app){throw 'Review release versions'}
$sdk="payment-sdk-java-$version"
$backend="local-backend-$app.jar"
$out=(New-Item -ItemType Directory -Force target/rehearsal).FullName
$files=@($backend,"$sdk.jar","$sdk-sources.jar","$sdk-javadoc.jar","$sdk.pom","frontend.zip")
foreach($old in Get-ChildItem $out -Force){
    if($old.PSIsContainer -or $old.Name -notin ($files+@('manifest.json','SHA256SUMS'))){
        throw "Unexpected file in $out. Move prior evidence before rebuilding."
    }
}
function Digest($path){(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()}
function Inspect-Package($file,$required){
    $archive=[IO.Compression.ZipFile]::OpenRead($file)
    try {
        $entries=$archive.Entries.FullName
        foreach($item in $required){if($item -notin $entries){throw "Missing $item in $file"}}
        if($entries -match '(^|/)(\.env|\.git/|node_modules/|.*\.(pem|key|p12|jks|log|map)$)'){throw "Unexpected file in $file"}
        foreach($entry in $archive.Entries){
            if($entry.FullName -notmatch '\.(yml|yaml|properties|js|java|xml|html|json)$'){continue}
            if($entry.FullName -match '^BOOT-INF/classes/(application.*[.]yml)$'){
                $resource="backend/local-backend/src/main/resources/$($Matches[1])"
                git ls-files --error-unmatch -- $resource | Out-Null
                if($LASTEXITCODE){throw 'Untracked backend profile'}
                git diff --quiet HEAD -- $resource
                if($LASTEXITCODE){throw 'Review changed backend profile'}
                $stream=$entry.Open()
                try {$actual=(Get-FileHash -InputStream $stream -Algorithm SHA256).Hash} finally {$stream.Dispose()}
                if($actual -ne (Digest $resource)){throw 'Packaged settings differ from source'}
            }
            $reader=[IO.StreamReader]::new($entry.Open())
            try {
                $content=$reader.ReadToEnd()
                if($content -match '-----BEGIN (RSA |EC )?PRIVATE KEY-----|gh[pousr]_[a-zA-Z0-9]{30}|[a-z]:[\\/]Users[\\/]|Bearer [a-zA-Z0-9_-]{24,}'){
                    throw "Inspect sensitive content in $($entry.FullName)"
                }
                if($entry.Name -eq 'index.html' -and $file.EndsWith('.zip')){
                    foreach($ref in [regex]::Matches($content,'(?:src|href)="/(assets/[^"]+)"')){
                        if($ref.Groups[1].Value -notin $entries){throw 'Broken static asset reference'}
                    }
                }
            } finally {$reader.Dispose()}
        }
    } finally {$archive.Dispose()}
}
foreach($stale in 'SHA256SUMS','manifest.json'){
    if(Test-Path "$out\$stale"){Remove-Item -LiteralPath "$out\$stale"}
}
$work=(New-Item -ItemType Directory -Path ("target\sdk-build-"+[guid]::NewGuid().ToString('N'))).FullName
try {
    Copy-Item payment-sdk-java/pom.xml $work
    New-Item -ItemType Directory "$work\src" | Out-Null
    Copy-Item payment-sdk-java/src/main "$work\src" -Recurse
    foreach($pass in 1,2){
        & mvn.cmd -B -ntp -f "$work\pom.xml" -Pdistribution clean package '-DskipTests'
        if($LASTEXITCODE){throw 'SDK distribution failed'}
        foreach($name in $files[1..3]){
            if($pass -eq 1){Copy-Item "$work\target\$name" $out -Force}
            elseif((Digest "$work\target\$name") -ne (Digest "$out\$name")){throw "Non-repeatable $name"}
        }
    }
    Copy-Item "$work\pom.xml" "$out\$sdk.pom" -Force
} finally {
    if((Split-Path $work) -eq (Resolve-Path target).Path -and (Split-Path $work -Leaf) -match '^sdk-build-[0-9a-f]{32}$'){
        Remove-Item -LiteralPath $work -Recurse -Force
    }
}
Copy-Item "backend/local-backend/target/$backend" $out -Force
$zip="$out\frontend.zip"
if(Test-Path $zip){Remove-Item -LiteralPath $zip}
$dist=(Resolve-Path frontend/dist).Path
$archive=[IO.Compression.ZipFile]::Open($zip,'Create')
try {
    foreach($asset in Get-ChildItem $dist -File -Recurse | Sort-Object FullName){
        $relative=$asset.FullName.Substring($dist.Length+1).Replace('\','/')
        $part=$archive.CreateEntry($relative)
        $part.LastWriteTime=[DateTimeOffset]::Parse('2026-01-01T00:00:00Z')
        $stream=$part.Open()
        try {
            $source=[IO.File]::OpenRead($asset.FullName)
            try {$source.CopyTo($stream)} finally {$source.Dispose()}
        } finally {$stream.Dispose()}
    }
} finally {$archive.Dispose()}
$pkg='com/rutvik/payment/sdk'
Inspect-Package "$out\$backend" @('BOOT-INF/classes/com/rutvik/payment/local/LocalApplication.class','BOOT-INF/classes/application.yml')
Inspect-Package "$out\$sdk.jar" @("$pkg/PaymentClient.class","$pkg/WebhookVerifier.class")
Inspect-Package "$out\$sdk-sources.jar" @("$pkg/PaymentClient.java","$pkg/WebhookVerifier.java")
Inspect-Package "$out\$sdk-javadoc.jar" @('index.html',"$pkg/PaymentClient.html","$pkg/WebhookVerifier.html")
Inspect-Package $zip (@('index.html')+@(Get-ChildItem frontend/dist/assets -File | ForEach-Object {"assets/$($_.Name)"}))
if((Digest "$out\$sdk.pom") -ne (Digest payment-sdk-java/pom.xml)){throw 'Incorrect SDK POM'}
$artifacts=foreach($file in $files){
    [ordered]@{name=$file;bytes=(Get-Item "$out\$file").Length;sha256=Digest "$out\$file"}
}
& powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1 -Demo -Smoke -Examples -PackagedConsumer
if($LASTEXITCODE){throw 'Packaged checkout failed'}
foreach($item in $artifacts){
    if((Digest "$out\$($item.name)") -ne $item.sha256){throw 'Artifact changed during verification'}
}
$manifest=[ordered]@{
    status='unpublished rehearsal';baseCommit=(git rev-parse HEAD);dirty=[bool](git status --porcelain)
    backend=$app;frontend=$web;sdk=$version;artifacts=$artifacts
}
$manifest|ConvertTo-Json -Depth 5|Set-Content "$out\manifest.json" -Encoding ascii
$hashes=foreach($file in ($files+'manifest.json')){"$(Digest "$out\$file")  $file"}
$hashes | Set-Content "$out\SHA256SUMS" -Encoding ascii
foreach($line in Get-Content "$out\SHA256SUMS"){
    $expected,$name=$line -split '  ',2
    if((Digest "$out\$name") -ne $expected){throw "Checksum mismatch $name"}
}
$hashes
