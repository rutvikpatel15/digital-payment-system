$ErrorActionPreference='Stop'
 $root=Split-Path $PSScriptRoot
 $source=Get-Content (Join-Path $root 'local-common.ps1') -Raw
$source=$source.Replace('$Project=$PSScriptRoot','$Project=$root').Replace([string][char]13,'')
 . ([scriptblock]::Create($source.Substring(0,$source.LastIndexOf('try {' + [char]10 + '  foreach(')))) -Action check
 $Project=Join-Path $root ('logs\check-'+[guid]::NewGuid())
 New-Item -ItemType Directory -Path $Project -Force | Out-Null
 function AdminPsql {return $script:state}
 function Initialize-RoleSecret([string]$sql){
   if($sql -notmatch 'rolpassword IS NULL' -or $sql -notmatch 'ALTER ROLE'){throw 'Missing guard'}
   $script:writes++
 }
 function Read-LocalPassword {throw 'Unexpected prompt'}
 try {
   $script:writes=0
   $script:state='empty'
   Initialize-LocalCredentials
   if($script:writes -ne 2 -or $env:JWT_SECRET.Length -ne 64 -or $env:DB_PASSWORD -eq $env:TEST_DB_PASSWORD){throw 'Initial generation failed'}
   $file=Join-Path $Project '.env'
   $digest=(Get-FileHash $file).Hash
   $script:state='set'
   Initialize-LocalCredentials
   if($script:writes -ne 2 -or (Get-FileHash $file).Hash -ne $digest){throw 'Existing credentials changed'}
   [IO.File]::WriteAllText($file,"JWT_SECRET=short")
   $digest=(Get-FileHash $file).Hash
   $rejected=$false
   try {Initialize-LocalCredentials} catch {$rejected=$_.Exception.Message -like '*JWT_SECRET*'}
   if(!$rejected -or (Get-FileHash $file).Hash -ne $digest){throw 'Incomplete configuration was modified or accepted'}
   Write-Host 'PASS partial setup, rerun and rejection of incomplete settings with simulated roles'
 } finally {
   $file=Join-Path $Project '.env'
   if(Test-Path -LiteralPath $file){Remove-Item -LiteralPath $file}
   Remove-Item -LiteralPath $Project
 }
 