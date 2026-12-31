# Generate review material locally. Preserve upstream texts without packaging unrelated build tools.
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
Add-Type -AssemblyName System.IO.Compression,System.IO.Compression.FileSystem
$out=(New-Item -Force -ItemType Directory target/notices).FullName
$writer=[IO.StreamWriter]::new("$out/THIRD-PARTY.txt",$false,[Text.UTF8Encoding]::new($false))
$missing=[Collections.Generic.List[string]]::new()
try {
    # PowerShell 5.1 cannot parse the empty package-lock root key.
    $rows=node -e "console.log(JSON.stringify(Object.entries(require('./frontend/package-lock.json').packages).map(([Name,Value])=>({Name,Value}))))"
    if($LASTEXITCODE){throw 'Cannot read lockfile'}
    foreach($pkg in ($rows|ConvertFrom-Json)){
        if(!$pkg.Name -or $pkg.Value.dev){continue}
        if($pkg.Name -notmatch '^node_modules/[\w@./-]+$' -or $pkg.Name.Contains('..')){throw 'Unexpected npm path'}
        $label="$($pkg.Name) $($pkg.Value.version) $($pkg.Value.license)"
        $writer.WriteLine("=== $label ===")
        $licenses=@(Get-ChildItem -LiteralPath "frontend/$($pkg.Name)" -File | Where-Object Name -Match '^(LICENSE|LICENCE|COPYING|NOTICE)([.-].*)?$')
        if(!$licenses){$missing.Add($label)}
        foreach($file in $licenses){$writer.WriteLine([IO.File]::ReadAllText($file.FullName))}
    }
    $jar=[IO.Compression.ZipFile]::OpenRead((Resolve-Path backend/local-backend/target/local-backend-1.0.0.jar).Path)
    try {
        foreach($entry in $jar.Entries | Where-Object FullName -Like 'BOOT-INF/lib/*.jar'){
            $writer.WriteLine("=== $($entry.Name) ===")
            $nested=[IO.Compression.ZipArchive]::new($entry.Open(),[IO.Compression.ZipArchiveMode]::Read)
            try {
                $texts=@($nested.Entries|Where-Object FullName -Match '^(META-INF/)?(NOTICE|LICENSE|LICENCE|COPYING)([.-][^/]*)?$')
                if(!$texts){$missing.Add($entry.Name)}
                foreach($text in $texts){
                    $reader=[IO.StreamReader]::new($text.Open())
                    try {$writer.WriteLine($reader.ReadToEnd())} finally {$reader.Dispose()}
                }
            } finally {$nested.Dispose()}
        }
    } finally {$jar.Dispose()}
} finally {$writer.Dispose()}
[IO.File]::WriteAllLines("$out/review-needed.txt",$missing)
Write-Host "$($missing.Count) packages without a recognized top-level license file. Inspect review-needed.txt."
