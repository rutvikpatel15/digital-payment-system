# Java 21 SDK quick start

Install from a checkout with `mvn.cmd -f payment-sdk-java/pom.xml -Pdistribution install`. This writes the development build to your own Maven cache. It is unpublished.

```xml
<dependency>
  <groupId>com.rutvik.payment</groupId>
  <artifactId>payment-sdk-java</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Follow [the executable example instructions](SDK_GUIDE.md) with the printed origin of a disposable demo. The [checkout source](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/CheckoutExample.java) demonstrates the full sequence.

- Configure PaymentClient.builder with the origin without /api/v1. Set connectTimeout, requestTimeout and maxRetries. Close clients after all callers finish.
- Register synthetic credentials, login and refresh explicitly. Supply the resulting access token to a new client per identity. The client does not persist credentials.
- The example provisions wallets and deposits over HTTP. The SDK reads wallet balances, transfers funds and submits a Movement using BigDecimal. Use one durable key per payment intent. Record that key and the exact request before sending.
- Replay the same request and key after uncertain acceptance. Poll payment by ID with a deadline. PENDING is not settlement. Check COMPLETED before refunding. Supply a separate key for each partial refund. The single-argument refund reverses the remainder.
- Handle PaymentException.Api by status and request ID. On PaymentException.Transport reconcile before resending. Automatic retries are limited to eligible reads and keyed payment submission. Never assume every write is retried.
- Verify exact webhook bytes before decoding. See [the receiver](../payment-sdk-java/src/test/java/com/rutvik/payment/sdk/LocalWebhookReceiver.java) and [Spring Boot wiring](SPRING_BOOT_INTEGRATION.md). Persist event IDs transactionally for durable deduplication.

Use [release rehearsal](RELEASE.md) to test actual Maven resolution with a separate fixture and no preinstalled SDK.
