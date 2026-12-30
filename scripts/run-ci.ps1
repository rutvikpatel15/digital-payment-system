[CmdletBinding()]
param([ValidateSet('ci','performance','release')][string]$Workflow='ci',[switch]$DryRun)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
. "$PSScriptRoot/dispatch-guard.ps1"
$repo='rutvikpatel15/digital-payment-system'
function Read-Git {
    $value=git @args
    if($LASTEXITCODE){throw 'Git command failed'}
    return $value
}
function Get-VerifiedHead {
    if((Read-Git rev-parse --show-toplevel).Replace('/','\') -ne $PWD.Path){throw 'Unexpected repository root'}
    $remote=Read-Git remote get-url origin
    if($remote -notin "https://github.com/$repo","https://github.com/$repo.git","git@github.com:$repo.git"){throw 'Unexpected origin'}
    if((Read-Git branch --show-current) -cne 'main'){throw 'Switch to main'}
    if(Read-Git status --porcelain --untracked-files=all){throw 'Commit intended changes and start with a clean tree'}
    Read-Git fetch --no-tags origin refs/heads/main | Out-Null
    $head=Read-Git rev-parse HEAD
    Assert-MainRevision $head (Read-Git rev-parse FETCH_HEAD)
    if(Read-Git status --porcelain --untracked-files=all){throw 'Tree changed during fetch'}
    return $head
}
Invoke-VerifiedDispatch { Get-VerifiedHead } {
    & "$PSScriptRoot\..\verify-before-ci.bat" | Out-Host
    return $LASTEXITCODE
} {
    param($sha)
    if($DryRun){Write-Host "Dry run passed for $Workflow.yml at $sha. Nothing dispatched.";return}
    if(!(Get-Command gh.exe -ErrorAction SilentlyContinue)){
        throw "GitHub CLI unavailable. See docs/GITHUB_ACTIONS.md. Select main and supply verified_sha=$sha after checking remote main again."
    }
    $body=@{ref='main';inputs=@{verified_sha=$sha}} | ConvertTo-Json -Compress
    $response=$body | gh.exe api --hostname github.com --method POST -H 'X-GitHub-Api-Version: 2026-03-10' "/repos/$repo/actions/workflows/$Workflow.yml/dispatches" --input -
    if($LASTEXITCODE){throw 'Dispatch request failed. Inspect Actions before retrying.'}
    $run=$response | ConvertFrom-Json
    if(!$run.workflow_run_id){throw 'No run ID returned. Inspect Actions before retrying.'}
    Write-Host "Run $($run.html_url)"
    $detail=gh.exe api --hostname github.com "/repos/$repo/actions/runs/$($run.workflow_run_id)"
    if($LASTEXITCODE){throw 'Run submitted. Check its URL for status.'}
    $status=$detail | ConvertFrom-Json
    Write-Host "$($status.status) $($status.conclusion)"
    if($status.head_sha -cne $sha){throw 'Remote SHA changed. Workflow guard should reject this run.'}
}
