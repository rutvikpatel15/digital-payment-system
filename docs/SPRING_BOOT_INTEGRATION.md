# Integrate another Spring Boot application

Install [the Java SDK locally](SDK_GUIDE.md). In a Java 21 Spring Boot 3.5.16 consumer with spring-boot-starter-web add:

```xml
<dependency>
  <groupId>com.rutvik.payment</groupId>
  <artifactId>payment-sdk-java</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

```yaml
payments:
  origin: ${PAYMENT_ORIGIN}
  token: ${PAYMENT_ACCESS_TOKEN}
  signing-secret: ${PAYMENT_SUBSCRIPTION_SECRET}
```

Use the backend origin without /api/v1, the raw bearer token and the returned per-subscription signing secret. Keep all three in the consumer's environment. The backend master key stays with the payment server.

Import [PaymentIntegration](../examples/spring/example/PaymentIntegration.java) with `@Import(PaymentIntegration.class)` in your application. It supplies a closeable PaymentClient bean, constructor injection, Orders and a POST /events receiver. Inject Orders into your checkout handler. Call submit with a persisted order key, source UUID, destination UUID and BigDecimal amount. Save the returned ID, wait for COMPLETED through status, then use refund with a distinct reversal key or remaining to reverse the outstanding amount.

The example maps API errors to a sanitized exception. Resolve uncertain transport failures by looking up the order before retrying. The bean represents one synthetic customer. Supply a refreshed token through a replacement client for a long-lived application. Do not share customer credentials across tenants.

The receiver verifies bytes before decoding. A real integration needs durable event ID deduplication and atomic application updates. Configure the receiver's own security to accept signed delivery on that exact path. Preserve authentication elsewhere.

Run `.\start-demo.bat -Smoke -Examples` on Windows. The consumer-example profile compiles the example and SDK sources as test code inside local-backend. [ConsumerCheck](../examples/spring/example/ConsumerCheck.java) exercises real isolated payments, replay and refunds and uses MockMvc for valid signed replay and invalid signatures. It uses a generated test signing key. Live signed transport is exercised separately by the SDK suite. No Spring dependency is added to the standalone SDK.
