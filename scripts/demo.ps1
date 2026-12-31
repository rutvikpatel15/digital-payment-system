# Runs only inside verify-isolated.ps1 after the database and API listener checks.
function Start-FixtureDemo {
    $base="http://127.0.0.1:$env:SERVER_PORT"
    $site="http://127.0.0.1:$uiPort"
    $spec=Invoke-RestMethod "$base/v3/api-docs" -TimeoutSec 30
    if(!$spec.paths.'/api/v1/payments'.post.responses.'202'){throw 'Missing payment contract'}
    $spec | ConvertTo-Json -Depth 80 | Set-Content "$dir/openapi.json" -Encoding UTF8
    if((Invoke-WebRequest "$base/swagger-ui/index.html" -UseBasicParsing -TimeoutSec 10).StatusCode -ne 200){throw 'Swagger UI unavailable'}
    $headers=@{Origin=$site;'Access-Control-Request-Method'='POST';'Access-Control-Request-Headers'='authorization,content-type'}
    $cors=Invoke-WebRequest "$base/api/v1/auth/login" -Method Options -Headers $headers -UseBasicParsing -TimeoutSec 10
    if($cors.Headers['Access-Control-Allow-Origin'] -ne $site){throw 'Demo CORS mismatch'}
    $password=[guid]::NewGuid().ToString('N')
    $account=& "$PSScriptRoot\payment-example.ps1" -Origin $base -Password $password
    if(!$account.wallet){throw 'Missing demonstration wallet'}
    & node "$PSScriptRoot/check-api.cjs" "$dir/openapi.json"
    if($LASTEXITCODE){throw 'OpenAPI and Postman definitions disagree'}
    if($Examples){
        try {
            $credentials=@{email=$account.email;password=$password}|ConvertTo-Json
            $env:EXAMPLE_TOKEN=(Invoke-RestMethod "$base/api/v1/auth/login" -Method Post -Body $credentials -ContentType application/json -TimeoutSec 10).accessToken
            $env:EXAMPLE_SIGNING_SECRET=[guid]::NewGuid().ToString('N')
            $env:EXAMPLE_WALLET=$account.wallet
            $env:EXAMPLE_RECIPIENT=$account.recipient
            if($PackagedConsumer){
                & "$PSScriptRoot\check-consumer.ps1" -Fixture $dir
                Write-Host 'PASS packaged consumers'
                return
            }
            & mvn.cmd -B -ntp -f backend/local-backend/pom.xml -Pconsumer-example test '-Dtest=ConsumerCheck' '-Djacoco.skip=true'
            if($LASTEXITCODE){throw 'Spring consumer example failed'}
        } finally {
            $env:EXAMPLE_TOKEN=$env:EXAMPLE_SIGNING_SECRET=$env:EXAMPLE_WALLET=$env:EXAMPLE_RECIPIENT=$null
        }
    }
    $ui=$null
    try {
        $env:VITE_API_BASE_URL=$base
        $env:VITE_MODE='local'
        $env:LOCAL_SHUTDOWN_DIR=$dir
        $private=@{}
        try {
            foreach($name in 'JWT_SECRET','WEBHOOK_MASTER_KEY','PGPASSWORD','TEST_DB_PASSWORD','DB_PASSWORD','DEMO_PASSWORD','ADMIN_PASSWORD'){
                $private[$name]=[Environment]::GetEnvironmentVariable($name)
                [Environment]::SetEnvironmentVariable($name,$null,'Process')
            }
            $ui=Start-Process node.exe -ArgumentList 'node_modules/vite/bin/vite.js','--host','127.0.0.1','--port',"$uiPort",'--strictPort' -WorkingDirectory (Resolve-Path frontend).Path -PassThru -WindowStyle Hidden -RedirectStandardOutput "$dir/vite.log" -RedirectStandardError "$dir/vite-error.log"
        } finally {
            foreach($name in $private.Keys){[Environment]::SetEnvironmentVariable($name,$private[$name],'Process')}
        }
        $loaded=$false
        for($i=0;$i -lt 40;$i++){
            if($ui.HasExited){throw "Vite exited. See $dir/vite-error.log"}
            try {
                $page=Invoke-WebRequest "$site/" -UseBasicParsing -TimeoutSec 2
                if($page.StatusCode -eq 200){$loaded=$true;break}
            } catch {Start-Sleep -Milliseconds 500}
        }
        if(!$loaded -or !(Get-NetTCPConnection -LocalPort $uiPort -OwningProcess $ui.Id -State Listen)){throw 'Vite startup timeout or port conflict'}
        if((Invoke-RestMethod "$site/actuator/health" -TimeoutSec 5).status -ne 'UP'){throw 'Vite proxy health failed'}
        Write-Host "Frontend $site   API $base/api/v1   DB 127.0.0.1:$env:PGPORT"
        Write-Host "Swagger $base/swagger-ui/index.html   OpenAPI $base/v3/api-docs   Health $base/actuator/health"
        if($Smoke){Write-Host 'PASS disposable demo';return}
        Write-Host "Synthetic login $($account.email)   Temporary password $password"
        Write-Host "Recipient wallet $($account.recipient)   Payment $($account.payment)"
        Write-Host 'Keep this console open. Run stop-demo.bat in another window to clean up.'
        while(!(Test-Path -LiteralPath "$dir\stop")){
            if($app.HasExited -or $ui.HasExited){throw "Demo process exited. Inspect $dir"}
            Start-Sleep -Milliseconds 500
        }
    } finally {
        if($ui -and !$ui.HasExited){
            [IO.File]::WriteAllText("$dir\frontend-$($ui.Id).stop",'')
            if(!$ui.WaitForExit(8000) -and !$ui.HasExited){$ui.Kill();$ui.WaitForExit()}
        }
    }
}
