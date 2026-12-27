param([Parameter(Mandatory=$true)][string]$Directory)
$ErrorActionPreference='Stop'
$Directory=(Resolve-Path -LiteralPath $Directory).Path
if((Split-Path $Directory) -ne (Join-Path $PSScriptRoot 'target') -or (Split-Path $Directory -Leaf) -notmatch '^performance-[0-9a-f]{32}$'){throw 'Expected an isolated performance directory'}
$rows=Get-Content -LiteralPath "$Directory\samples.json" -Raw | ConvertFrom-Json
$rows | Export-Csv -LiteralPath "$Directory\samples.csv" -NoTypeInformation -Encoding UTF8
$summary=$rows | Where-Object scenario -eq 'completion'
$peak=($summary|Measure-Object p95 -Maximum).Maximum
$chart=foreach($r in $summary){
    $width=[math]::Round(100*$r.p95/$peak)
    '<div class="bar"><span>{0} users / run {1}</span><div><b style="width:{2}%"></b></div><strong>{3:N1} ms</strong></div>' -f [int]$r.users,[int]$r.round,$width,[double]$r.p95
}
function Format-Results($records,$fields){
    $records|ForEach-Object {
        $obj=[ordered]@{}
        foreach($f in $fields){
            $value=$_.$f
            if($value -is [double] -or $value -is [decimal]){$value=[math]::Round($value,3)}
            $obj[$f]=$value
        }
        [pscustomobject]$obj
    }|ConvertTo-Html -Fragment
}
$batch=Format-Results $summary @('users','round','seconds','requests','rps','tps','queuePerSecond','timeouts','errorPct','active','waiting','lockWaiters','threads','heapMiB','cpuCores','gcMs')
$detail=Format-Results $rows @('users','round','scenario','success','failed','min','mean','p50','p90','p95','p99','max')
@"
<!doctype html><html lang="en"><meta charset="utf-8"><title>Payment benchmark</title>
<style>body{font:15px system-ui;margin:4%;background:#f1f5f6;color:#132e45}table{width:100%;border-collapse:collapse;background:white;font-variant-numeric:tabular-nums}td,th{padding:8px;text-align:right;border-bottom:1px solid #dde6ec}th{background:#15344c;color:white;position:sticky;top:0}.bar{display:grid;grid-template-columns:140px 1fr 140px;gap:15px;padding:5px}b{background:#008274;height:18px;display:block}h2{margin-top:2em}section{overflow:auto}</style>
<h1>Local payment benchmark</h1><p>PostgreSQL 18 / Java 21 &middot; Poll interval $([int]$summary[0].poll) ms &middot; Synthetic funds only</p>
<h2>Payment completion p95</h2>$chart
<h2>Batch throughput and resource peaks</h2><p>Rates include queue drain. TPS counts completed payment journeys. CPU shows average cores. GC shows elapsed collection milliseconds.</p><section>$batch</section>
<h2>Latency in milliseconds</h2><p>Nearest rank. Completion includes submission and status observation. Webhook spans event creation to acknowledged delivery.</p><section>$detail</section></html>
"@ | Set-Content -LiteralPath "$Directory\index.html" -Encoding UTF8
Write-Host "Report $Directory\index.html"
