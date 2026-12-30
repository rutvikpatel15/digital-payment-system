function Assert-MainRevision([string]$Local,[string]$Remote){
    if($Local -cnotmatch '^[0-9a-f]{40}$' -or $Remote -cne $Local){
        throw 'Remote main differs from local HEAD'
    }
}
# Orchestration is independent of the transport so tests never contact GitHub.
function Invoke-VerifiedDispatch([scriptblock]$Snapshot,[scriptblock]$Verify,[scriptblock]$Dispatch){
    $expected=& $Snapshot
    if($expected -cnotmatch '^[0-9a-f]{40}$'){throw 'Invalid commit'}
    Write-Host "Checking commit $expected"
    $result=& $Verify
    if($result -isnot [int] -or $result -ne 0){throw 'Local verification failed'}
    $current=& $Snapshot
    if($current -cne $expected){throw 'Commit changed during verification'}
    & $Dispatch $expected
}
