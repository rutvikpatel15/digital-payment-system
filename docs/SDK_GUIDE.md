# Use the Java payment SDK

The SDK is a standalone Java 21 module using the JDK HTTP client and Jackson. Install the snapshot from this repository into your own Maven cache. It is not published on Maven Central.

```powershell
mvn.cmd -f payment-sdk-java/pom.xml install
cd payment-sdk-java
mvn.cmd test-compile dependency:build-classpath "-Dmdep.outputFile=target/cp.txt"
$cp = "target/test-classes;target/classes;" + (Get-Content target/cp.txt -Raw).Trim()
$env:DEMO_ORIGIN = Read-Host 'Local backend origin without /api/v1'
java -cp $cp com.rutvik.payment.sdk.CheckoutExample $env:DEMO_ORIGIN
cd ..
```

On Linux or macOS use mvn and colon-separated classpath entries. [SDK README](../payment-sdk-java/README.md) contains the consumer Maven dependency and initialization. [CheckoutExample](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/CheckoutExample.java) registers synthetic credentials, signs in, rotates the refresh token, and runs a complete purchase and refund. Wallet creation and deposits use explicit local HTTP calls. Use one client per credential lifecycle, close it with try-with-resources, and create a new authenticated client after refresh.

The example sets a three-second connection timeout, ten-second request timeout and one retry. PaymentException.Api includes status and requestId. Transport errors may follow a committed write. Inspect status and reuse the same key. Protocol errors indicate an unexpected response. Avoid logging raw tokens, secrets or response bodies.

For single operations use [LocalExample](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/LocalExample.java) from the SDK directory with the same classpath and DEMO_ORIGIN. Supply DEMO_ACCESS_TOKEN or DEMO_EMAIL and DEMO_PASSWORD in the process environment. For cancellation set DEMO_PAYMENT to a pending ID and run `java -cp $cp com.rutvik.payment.sdk.LocalExample cancel`. A 409 can indicate settlement won. Read status before considering a refund.

The [live tests](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/LivePaymentTest.java) register and rotate webhook subscriptions. [LocalWebhookReceiver](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/LocalWebhookReceiver.java) verifies raw bytes, Webhook-Timestamp and Webhook-Signature and deduplicates event IDs. Keep the returned subscription secret private. Run the full [isolated workflow](TESTING.md) to exercise the example and signed receiver. Standalone Maven verify skips the live cases.

## Customer refund history

With a signed-in PaymentClient and a payment UUID, read `var history = client.refunds(paymentId, 0, 20);`. Inspect `history.totalRefunded()` and `history.remainingRefundable()` as BigDecimal. Iterate `history.refunds()` and advance the zero-based page while `history.hasMore()`. Each page includes payment-wide totals. Never add the totals from separate pages together.

Payment submission remains backward compatible. Keep the business order key durable across client restarts and reuse it with the identical movement. Browser checkout reservation is an optional [HTTP operation](API_GUIDE.md). The SDK does not store browser checkout state.
