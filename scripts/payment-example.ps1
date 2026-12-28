param([string]$Origin='http://127.0.0.1:8181',[string]$Password=[guid]::NewGuid().ToString('N'))
$ErrorActionPreference='Stop'
if($Origin -notmatch '^http://(localhost|127\.0\.0\.1):[0-9]{1,5}$'){throw 'Use a loopback API origin'}
function Invoke-ExampleApi($method,$route,$token,$body,$key) {
    $headers=@{'X-Correlation-ID'=[guid]::NewGuid().ToString()}
    if($token){$headers.Authorization="Bearer $token"}
    if($key){$headers['Idempotency-Key']=$key}
    $options=@{Method=$method;Uri="$Origin/api/v1/$route";Headers=$headers;TimeoutSec=15;MaximumRedirection=0}
    if($body){$options.Body=($body|ConvertTo-Json -Compress);$options.ContentType='application/json'}
    Invoke-RestMethod @options
}
function New-ExampleWallet {
    $credentials=@{email=([guid]::NewGuid().ToString('N')+'@example.test');password=$Password}
    $null=Invoke-ExampleApi POST auth/register $null $credentials
    $token=(Invoke-ExampleApi POST auth/login $null $credentials).accessToken
    $user=Invoke-ExampleApi GET auth/me $token
    $wallet=Invoke-ExampleApi POST "wallets?ownerId=$($user.id)" $token
    @{email=$user.email;token=$token;wallet=$wallet.id}
}
$a=New-ExampleWallet
$b=New-ExampleWallet
$wallet=$a.wallet
$token=$a.token
$null=Invoke-ExampleApi POST "wallets/$wallet/deposits?amount=100" $token $null ([guid]::NewGuid().ToString())
$movement=@{sourceWallet=$wallet;destinationWallet=$b.wallet;amount=5}
$null=Invoke-ExampleApi POST wallets/transfers $token $movement ([guid]::NewGuid().ToString())
$movement.amount=20
$key=[guid]::NewGuid().ToString()
$id=(Invoke-ExampleApi POST payments $token $movement $key).id
if((Invoke-ExampleApi POST payments $token $movement $key).id -ne $id){throw 'Replay mismatch'}
$deadline=[DateTime]::UtcNow.AddSeconds(30)
do {
    $status=(Invoke-ExampleApi GET "payments/$id" $token).status
    if($status -ne 'PENDING'){break}
    Start-Sleep -Milliseconds 250
} while([DateTime]::UtcNow -lt $deadline)
if($status -ne 'COMPLETED'){throw "Payment status $status"}
$partial=Invoke-ExampleApi POST "payments/$id/refund?amount=3" $token $null ([guid]::NewGuid().ToString())
$remaining=Invoke-ExampleApi POST "payments/$id/refund" $token
if($partial.amount -ne 3 -or $remaining.amount -ne 17){throw 'Unexpected refund amounts'}
$rows=Invoke-ExampleApi GET "transactions?walletId=$wallet" $token
$pdf=Invoke-WebRequest "$Origin/api/v1/payments/$id/document" -UseBasicParsing -Headers @{Authorization="Bearer $token"} -MaximumRedirection 0 -TimeoutSec 15
if(!$rows -or [Text.Encoding]::ASCII.GetString($pdf.Content,0,4) -ne '%PDF'){throw 'Missing statement or receipt'}
foreach($owner in $a,$b){
    $check=Invoke-ExampleApi GET "wallets/$($owner.wallet)/reconciliation" $owner.token
    if(!$check.reconciled){throw 'Reconciliation mismatch'}
}
if((Invoke-ExampleApi GET "wallets/$wallet" $token).balance -ne 95 -or (Invoke-ExampleApi GET "payments/$id" $token).status -ne 'REFUNDED'){throw 'Final state mismatch'}
Write-Host 'PASS registration, login, deposit, transfer, replay, settlement, two refunds, history, PDF and reconciliation. Balance INR 95.'
[pscustomobject]@{email=$a.email;wallet=$wallet;recipient=$b.wallet;payment=$id}
