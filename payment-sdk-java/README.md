# Java 21 payment SDK

Use the simulated local backend at http://localhost:8181. The distributed payment service has different list and refund contracts. This standalone Maven module uses the JDK HTTP client and Jackson Databind. No Spring application or database is needed to build it.

## Install from the repository root

```powershell
mvn -f payment-sdk-java/pom.xml verify
mvn -f payment-sdk-java/pom.xml install
```

The second command installs a snapshot in your local Maven cache. No public package is required. Add this dependency to a Java 21 consumer.

```xml
<dependency>
  <groupId>com.rutvik.payment</groupId>
  <artifactId>payment-sdk-java</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

## Read a wallet

Supply a simulated account's raw access token and owned wallet UUID through the environment. Keep tokens out of source control, logs and shell history.

```java
import com.rutvik.payment.sdk.PaymentClient;
import java.time.Duration;
import java.util.UUID;

class Balance {
    public static void main(String[] args) {
        try (var client = PaymentClient.builder()
                .baseUrl("http://localhost:8181")
                .accessToken(System.getenv("DEMO_ACCESS_TOKEN"))
                .connectTimeout(Duration.ofSeconds(3))
                .requestTimeout(Duration.ofSeconds(10))
                .maxRetries(2)
                .build()) {
            var wallet = client.wallet(UUID.fromString(System.getenv("DEMO_WALLET")));
            System.out.println(wallet.balance());
        }
    }
}
```

## Run the compiled example with PowerShell 5.1

Start the local app with the repository's start-local.bat on a disposable setup. Use two synthetic accounts and fund the sender through the UI. The [example](src/test/java/com/rutvik/payment/sdk/LocalExample.java) uses DEMO_ACCESS_TOKEN or logs in with DEMO_EMAIL and DEMO_PASSWORD supplied by your environment. Never use banking credentials. Each CLI invocation without a token creates a login session.

```powershell
Set-Location payment-sdk-java
mvn test-compile dependency:build-classpath "-Dmdep.outputFile=target/cp.txt"
if ($LASTEXITCODE) { throw 'Could not build SDK classpath' }
$cp = "target/test-classes;target/classes;" + (Get-Content target/cp.txt -Raw).Trim()
$example = 'com.rutvik.payment.sdk.LocalExample'
$env:DEMO_WALLET = Read-Host 'Sender wallet UUID'
java -cp $cp $example balance
java -cp $cp $example history
$env:DEMO_DESTINATION = Read-Host 'Other synthetic wallet UUID'
$env:DEMO_AMOUNT = '2.30'
$env:DEMO_KEY = [guid]::NewGuid().ToString()
java -cp $cp $example create
$env:DEMO_PAYMENT = Read-Host 'Payment UUID from create'
java -cp $cp $example status
```

After COMPLETED, these commands exercise partial and remaining refunds. The receipt command creates a PDF in the current directory and refuses to overwrite an existing file.

```powershell
java -cp $cp $example receipt
$env:DEMO_AMOUNT = '0.30'
$env:DEMO_KEY = [guid]::NewGuid().ToString()
java -cp $cp $example partial
java -cp $cp $example refund
```

Use `cancel` only while PENDING. A worker may win the race. Use `transfer` for a separate synchronous movement with a new key. Never send a transfer to compensate for an uncertain payment result.

## Contract and failures

* Use an unauthenticated client for register(Credentials), login(Credentials) and refresh(Refresh). Build a separate authenticated client with the returned accessToken for me(), logout(Refresh) and wallet operations. Replace the client after refresh. Share a built client across threads for one identity and close it once all work finishes.
* The origin excludes /api/v1. Use HTTPS outside loopback. Redirects are disabled. JSON request names use camel case. Response records map SQL snake case, retain server status strings and expose timestamps as strings. Monetary amounts use BigDecimal with at most two fractional digits.
* payments(wallet, page, size) and transfers(wallet, page, size) return arrays as immutable lists. Start at page zero, use sizes 1–100 and stop on a short page. transactions uses an inclusive date range, an operation ID search and 25 rows per page. Concurrent inserts can shift pages.
* Persist one unique key with each intent before calling createPayment. Reuse the same key and body after an ambiguous outcome. Replays can show a later status. Changed payloads can return 400. Use visible ASCII without spaces, up to 255 characters for payment, 248 for transfer and 120 for partial refund. Full refund uses the server's remaining key.
* Only GET and keyed payment submission receive SDK retries on I/O failures other than SSL errors or HTTP 502/503/504 without Retry-After. Defaults allow two extra attempts with randomized waits of 1–100 then 1–200 ms. Maximum four retries. Timeouts apply per attempt. Set maxRetries(0) to disable automatic SDK retries.
* Catch PaymentException.Api and inspect status() for HTTP errors including 401, 403 and 409. PaymentException.Transport leaves write outcome uncertain. PaymentException.Protocol indicates invalid JSON or PDF representation. Errors omit raw bodies. No automatic login, polling or refund occurs.
* Tests use only an ephemeral IPv4 loopback server. Find coverage under target/site/jacoco/index.html. A successful mock suite does not establish compatibility with a running deployment.

## Webhook subscriptions

Use an authenticated client. The operator must configure the master key and exact destination allowlist first. The example registers a subscription, hands its one-time secret directly to the caller's protected storage and reads the first delivery page. Never print the secret.

```java
import com.rutvik.payment.sdk.PaymentClient;
import java.util.UUID;
import java.util.function.Consumer;

class SubscriptionExample {
    static UUID register(PaymentClient client, String allowedUrl, Consumer<String> saveSecret) {
        var issued = client.registerWebhook(new PaymentClient.WebhookEndpoint(allowedUrl));
        saveSecret.accept(issued.secret());
        UUID id = issued.subscription().id();
        for (var delivery : client.deliveries(id, false, 0, 20)) {
            System.out.println(delivery.id() + " " + delivery.status());
        }
        return id;
    }

    static void recover(PaymentClient client, UUID subscription, UUID delivery) {
        var history = client.attempts(subscription, delivery, 0, 20);
        if (!history.isEmpty() && client.deliveries(subscription, true, 0, 100)
                .stream().anyMatch(item -> item.id().equals(delivery))) {
            client.retryWebhook(subscription, delivery);
        }
    }
}
```

Use webhooks(page,size) to retrieve subscriptions, enableWebhook(id,false) to pause and enableWebhook(id,true) to resume. Both updateWebhook(id,endpoint) and rotateWebhook(id) return fresh credentials. Delete with deleteWebhook(id) only when the history is no longer needed. Management writes never receive automatic SDK retries.

Use WebhookVerifier.verify with the original bytes and the Webhook-Timestamp and Webhook-Signature headers. Store the verified event ID together with the business change to prevent duplicate processing. See [verification and replay defense](../docs/WEBHOOK_SECURITY.md).

Run the [local receiver](src/test/java/com/rutvik/payment/sdk/LocalWebhookReceiver.java) through [the live test](src/test/java/com/rutvik/payment/sdk/LivePaymentTest.java) from the repository root.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-isolated.ps1
```

The script starts only isolated loopback fixtures. See [delivery lifecycle and payloads](../docs/WEBHOOKS.md) and [recovery procedures](../docs/WEBHOOK_RECOVERY.md).
