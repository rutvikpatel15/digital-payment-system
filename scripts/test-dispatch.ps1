$ErrorActionPreference='Stop'
. "$PSScriptRoot/dispatch-guard.ps1"
foreach($case in 'failure','changed','mismatch','success'){
    $state=@{calls=0;sent=0}
    $blocked=$false
    try {
        Invoke-VerifiedDispatch {
            $state.calls++
            if($case -eq 'mismatch'){Assert-MainRevision ('a'*40) ('b'*40)}
            if($case -eq 'changed' -and $state.calls -eq 2){return ('b'*40)}
            return ('a'*40)
        } {
            if($case -eq 'failure'){return 1}
            return 0
        } {
            param($commit)
            $state.sent++
            if($commit -ne ('a'*40)){throw 'Wrong SHA'}
        }
    }catch{$blocked=$true}
    if($case -eq 'success'){
        if($blocked -or $state.sent -ne 1 -or $state.calls -ne 2){throw 'Mock dispatch failed'}
    }elseif(!$blocked -or $state.sent){throw "Unexpected dispatch for $case"}
}
