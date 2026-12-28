param([ValidateRange(1,16)][int]$Choice)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
$actions=@(
 'Check prerequisites','Configure persistent local environment','Build backend','Build frontend',
 'Start local application','Stop local application','Restart local application','Run isolated verification',
 'Run Java SDK tests','Run frontend tests','Run safe performance baseline','Start isolated demo',
 'Open local Swagger UI','Open local frontend','View local status','Exit'
)
function Invoke-MenuAction([int]$number) {
    switch($number){
        1 { & .\check-prerequisites.bat }
        2 { & .\setup-local.bat }
        3 { & mvn.cmd -B -ntp -f backend/pom.xml package '-DskipTests' }
        4 { & npm.cmd --prefix frontend run build }
        5 { & .\start-local.bat }
        6 { & .\stop-local.bat }
        7 { & .\restart-local.bat }
        8 { & powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1 }
        9 { & mvn.cmd -B -ntp -f payment-sdk-java/pom.xml verify }
        10 { & npm.cmd --prefix frontend run test }
        11 { & .\run-baseline-tests.bat }
        12 { & .\start-demo.bat }
        13 { Start-Process 'http://localhost:8181/swagger-ui/index.html';return }
        14 { Start-Process 'http://localhost:5181';return }
        15 { & .\status-local.bat }
    }
    if($LASTEXITCODE){throw "Exit code $LASTEXITCODE. See docs/TROUBLESHOOTING.md"}
}
do {
    if($Choice){$number=$Choice}
    else {
        Write-Host 'Digital Payment System | 12 uses a disposable DB. 2 and 5-7 use persistent mode.'
        for($i=0;$i -lt $actions.Count;$i++){Write-Host ("{0,2}. {1}" -f ($i+1),$actions[$i])}
        $answer=Read-Host 'Choose 1-16'
        if($answer -notmatch '^([1-9]|1[0-6])$'){Write-Warning 'Choose a listed number';continue}
        $number=[int]$answer
    }
    if($number -eq 16){exit 0}
    try {
        Invoke-MenuAction $number
        Write-Host "Finished $($actions[$number-1])"
    } catch {
        Write-Warning $_.Exception.Message
        if($Choice){exit 1}
    }
} while(!$Choice)
exit 0
