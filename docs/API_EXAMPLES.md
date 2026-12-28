# Try the payment lifecycle

Run against a disposable local origin. The examples create two synthetic customers and move simulated funds. Never put real credentials in shell history.

## Windows PowerShell 5.1

```powershell
$origin = Read-Host 'API origin, including port, without /api/v1'
$demo = & .\scripts\payment-example.ps1 -Origin $origin
$demo | Format-List
```

[The complete PowerShell source](../scripts/payment-example.ps1) registers, logs in, creates wallets, deposits 100, transfers 5, submits and replays a payment of 20, checks settlement, refunds 3 and 17, validates history and the PDF signature, and reconciles both wallets. It generates its own disposable password and omits tokens from output.

## curl with Bash, jq and OpenSSL

Use an isolated origin. This Bash walkthrough is provided for Unix developers and has not been executed on Windows. It writes a uniquely named local receipt.

```bash
(
set -eu
read -rp 'Loopback API origin including port: ' origin
[[ $origin =~ ^http://(127\.0\.0\.1|localhost):[0-9]+$ ]] || exit 1
api="$origin/api/v1"
key() { openssl rand -hex 16; }
customer() {
  body=$(jq -nc --arg email "$(key)@example.test" --arg password "$(key)" '{email:$email,password:$password}')
  curl -fsS --max-time 15 -H 'Content-Type: application/json' -d "$body" "$api/auth/register" >/dev/null
  curl -fsS --max-time 15 -H 'Content-Type: application/json' -d "$body" "$api/auth/login" | jq -er .accessToken
}
call() {
  local route=$1
  shift
  curl -fsS --max-time 15 -H "Authorization: Bearer $token" "$@" "$api/$route"
}
wallet() {
  local owner
  owner=$(call auth/me | jq -er .id)
  call "wallets?ownerId=$owner" -X POST | jq -er .id
}
token=$(customer)
to=$(wallet)
token=$(customer)
from=$(wallet)
call "wallets/$from/deposits?amount=100" -X POST -H "Idempotency-Key: $(key)"
movement() { jq -nc --arg a "$from" --arg b "$to" --argjson n "$1" '{sourceWallet:$a,destinationWallet:$b,amount:$n}'; }
call wallets/transfers -H 'Content-Type: application/json' -H "Idempotency-Key: $(key)" -d "$(movement 5)"
intent=$(key)
submit() { call payments -H 'Content-Type: application/json' -H "Idempotency-Key: $intent" -d "$(movement 20)" | jq -er .id; }
id=$(submit)
test "$(submit)" = "$id"
for i in {1..30}; do
  state=$(call "payments/$id" | jq -er .status)
  if [ "$state" != PENDING ]; then break; fi
  sleep 1
done
test "$state" = COMPLETED
call "payments/$id/refund?amount=3" -X POST -H "Idempotency-Key: $(key)"
call "payments/$id/refund" -X POST
call "payments/$id" | jq -e '.status=="REFUNDED"'
call "transactions?walletId=$from&page=0"
call "payments/$id/document" -o "$id.pdf"
call "wallets/$from/reconciliation" | jq -e '.reconciled and .balance==95'
)
```

## Java 21

[CheckoutExample.java](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/CheckoutExample.java) is a complete executable alternative. It funds 100, transfers 1, submits 10 with replay, refunds 2.50 and the rest, checks five entries and a final balance of 99, and saves the PDF. See [SDK commands](SDK_GUIDE.md).
