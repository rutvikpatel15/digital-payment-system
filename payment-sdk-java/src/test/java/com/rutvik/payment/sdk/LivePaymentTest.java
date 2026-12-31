package com.rutvik.payment.sdk;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static com.rutvik.payment.sdk.PaymentClient.*;

/** Only enabled by the isolated PostgreSQL verification runner. */
@EnabledIfEnvironmentVariable(named = "PAYMENT_FIXTURE_API_PORT", matches = "[0-9]+")
class LivePaymentTest {
    private final String origin = "http://127.0.0.1:" + System.getenv("PAYMENT_FIXTURE_API_PORT");
    private final ObjectMapper json = new ObjectMapper();

    private JsonNode request(HttpClient http, String route, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(origin + route)).timeout(Duration.ofSeconds(15));
        if (token != null) {
            request.header("Authorization", "Bearer " + token)
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .POST(HttpRequest.BodyPublishers.noBody());
        }
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, response.statusCode(), route);
        return json.readTree(response.body());
    }

    @Test void openApiMatchesClientOperations() throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            var api = request(http, "/v3/api-docs", null);
            var paths = api.required("paths");
            for (var route : List.of("auth/register","auth/login","auth/refresh","auth/logout",
                    "wallets/transfers","payments","payments/{id}/cancel","payments/{id}/refund")) {
                assertTrue(paths.required("/api/v1/" + route).has("post"), route);
            }
            for (var route : List.of("auth/me","wallets/{id}","wallets/{id}/transfers",
                    "transactions","payments","payments/{id}","payments/{id}/document")) {
                assertTrue(paths.required("/api/v1/" + route).has("get"), route);
            }
            var submit = paths.required("/api/v1/payments").required("post");
            assertTrue(submit.required("responses").has("202"));
            var schema = submit.at("/responses/202/content/application~1json/schema/$ref").asText();
            assertTrue(schema.startsWith("#/"));
            var responseFields = api.at(schema.substring(1)).required("properties");
            for (String field : List.of("id","source_wallet","destination_wallet","amount","status","transfer_id","statusUrl")) {
                assertTrue(responseFields.has(field),field);
            }
            assertTrue(submit.required("parameters").findValuesAsText("name").contains("Idempotency-Key"));
            var ref = submit.at("/requestBody/content/application~1json/schema/$ref").asText();
            assertTrue(ref.startsWith("#/"));
            var fields = api.at(ref.substring(1)).required("properties");
            for (String field : List.of("sourceWallet","destinationWallet","amount")) assertTrue(fields.has(field));
            assertTrue(paths.required("/api/v1/payments/{id}/document")
                    .at("/get/responses/200/content").has("application/pdf"));
        }
    }

    private Credentials account() {
        return new Credentials(UUID.randomUUID() + "@example.test", UUID.randomUUID().toString());
    }

    private UUID createWallet(HttpClient http, String token) throws Exception {
        try (var client = builder().baseUrl(origin).accessToken(token).build()) {
            return UUID.fromString(request(http, "/api/v1/wallets?ownerId=" + client.me().id(), token)
                    .required("id").asText());
        }
    }

    private void await(java.util.function.BooleanSupplier finished) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(25).toNanos();
        while (!finished.getAsBoolean()) {
            if (System.nanoTime() >= deadline) fail("Timed out waiting for webhook recovery");
            Thread.sleep(100);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named="PAYMENT_RECEIVER_PORT",matches="[0-9]+")
    void signedWebhookJourney() throws Exception {
        int port = Integer.parseInt(System.getenv("PAYMENT_RECEIVER_PORT"));
        var endpoint = new WebhookEndpoint("http://127.0.0.1:" + port + "/events");
        try (var http = HttpClient.newHttpClient(); var auth = builder().baseUrl(origin).build()) {
            var routes = request(http, "/v3/api-docs", null).required("paths");
            assertTrue(routes.required("/api/v1/webhooks").has("post"));
            assertTrue(routes.required("/api/v1/webhooks/{id}/deliveries/{delivery}/retry").has("post"));
            String token = auth.register(account()).accessToken();
            String other = auth.register(account()).accessToken();
            UUID from = createWallet(http,token);
            UUID to = createWallet(http,other);
            request(http,"/api/v1/wallets/"+from+"/deposits?amount=20.00",token);
            try (var client = builder().baseUrl(origin).accessToken(token).build();
                 var outsider = builder().baseUrl(origin).accessToken(other).build()) {
                var issued = client.registerWebhook(endpoint);
                UUID id = issued.subscription().id();
                try (var receiver = new LocalWebhookReceiver(port,issued.secret())) {
                    assertFalse(issued.toString().contains(issued.secret()));
                    assertEquals(1,client.webhooks(0,10).size());
                    assertEquals(404,assertThrows(PaymentException.Api.class,() -> outsider.rotateWebhook(id)).status());
                    assertEquals(404,assertThrows(PaymentException.Api.class,() -> outsider.deliveries(id,false,0,10)).status());
                    assertEquals(400,assertThrows(PaymentException.Api.class,() ->
                            client.registerWebhook(new WebhookEndpoint("http://127.0.0.1:5435/"))).status());
                    assertFalse(client.enableWebhook(id,false).enabled());
                    client.transfer(new Movement(from,to,BigDecimal.ONE),UUID.randomUUID().toString());
                    assertTrue(client.deliveries(id,false,0,10).isEmpty());
                    client.enableWebhook(id,true);
                    client.transfer(new Movement(from,to,BigDecimal.ONE),UUID.randomUUID().toString());
                    await(() -> receiver.duplicates()==1 && client.deliveries(id,false,0,10).getFirst().status().equals("DELIVERED"));
                    var first = client.deliveries(id,false,0,10).getFirst();
                    assertEquals(List.of(204,503),client.attempts(id,first.id(),0,10).stream().map(Attempt::httpStatus).toList());
                    assertEquals(1,receiver.events().size());
                    var updated = client.updateWebhook(id,endpoint);
                    receiver.rotate(updated.secret());
                    var rotated = client.rotateWebhook(id);
                    assertNotEquals(updated.secret(),rotated.secret());
                    // Previous verifier must reject the new key. Requeue after installing the replacement.
                    client.transfer(new Movement(from,to,BigDecimal.ONE),UUID.randomUUID().toString());
                    await(() -> !client.deliveries(id,true,0,10).isEmpty());
                    var dead = client.deliveries(id,true,0,10).getFirst();
                    assertEquals(401,client.attempts(id,dead.id(),0,10).getFirst().httpStatus());
                    receiver.rotate(rotated.secret());
                    client.retryWebhook(id,dead.id());
                    await(() -> receiver.events().size()==2);
                    var movement = new Movement(from,to,BigDecimal.TEN);
                    var key = UUID.randomUUID().toString();
                    UUID payment = client.createPayment(movement,key).id();
                    assertEquals(payment,client.createPayment(movement,key).id());
                    await(() -> client.payment(payment).status().equals("COMPLETED"));
                    client.refund(payment,new BigDecimal("2.50"),UUID.randomUUID().toString());
                    client.refund(payment);
                    UUID declined = client.createPayment(new Movement(from,to,new BigDecimal("50")),UUID.randomUUID().toString()).id();
                    await(() -> client.payment(declined).status().equals("FAILED"));
                    await(() -> receiver.events().size()==10 && client.deliveries(id,false,0,20).stream()
                            .allMatch(d -> d.status().equals("DELIVERED")));
                    var lifecycle = receiver.events().stream().filter(e -> e.correlationId().equals(payment)).toList();
                    assertEquals(6,lifecycle.size());
                    assertEquals(Set.of("payment.created","payment.completed","payment.partially_refunded",
                            "payment.refunded","refund.completed"),new HashSet<>(lifecycle.stream()
                            .map(WebhookVerifier.Event::type).toList()));
                    assertTrue(receiver.events().stream().anyMatch(e -> e.type().equals("payment.failed")
                            && e.resourceId().equals(declined)));
                    assertEquals(new BigDecimal("17.00"),client.wallet(from).balance());
                } finally { client.deleteWebhook(id); }
                assertTrue(client.webhooks(0,10).isEmpty());
            }
        }
    }

    @Test void asynchronousJourney() throws Exception {
        try (var http = HttpClient.newHttpClient(); var auth = builder().baseUrl(origin).build()) {
            var credentials = account();
            auth.register(credentials);
            var session = auth.refresh(new Refresh(auth.login(credentials).refreshToken()));
            var token = session.accessToken();
            UUID source = createWallet(http, token);
            UUID destination = createWallet(http, auth.register(account()).accessToken());
            request(http, "/api/v1/wallets/" + source + "/deposits?amount=20.00", token);
            try (var client = builder().baseUrl(origin).accessToken(token).build()) {
                assertEquals(0, client.wallet(source).balance().compareTo(new BigDecimal("20")));
                assertEquals(403, assertThrows(PaymentException.Api.class, () -> client.wallet(destination)).status());
                var transfer = client.transfer(new Movement(source, destination, BigDecimal.ONE), UUID.randomUUID().toString());
                assertEquals(source, transfer.sourceWallet());
                var movement = new Movement(source, destination, BigDecimal.TEN);
                var key = UUID.randomUUID().toString();
                var payment = client.createPayment(movement, key);
                assertEquals("PENDING", payment.status());
                assertEquals(payment.id(), client.createPayment(movement, key).id());
                long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
                while ("PENDING".equals(payment.status()) && System.nanoTime() < deadline) {
                    Thread.sleep(100);
                    payment = client.payment(payment.id());
                }
                assertEquals("COMPLETED", payment.status());
                assertNotNull(payment.transferId());
                assertEquals(1, client.payments(source, 0, 20).size());
                assertEquals(2, client.transfers(source, 0, 20).size());
                assertTrue(client.receipt(payment.id()).length > 5);
                var partial = client.refund(payment.id(), new BigDecimal("3.25"), UUID.randomUUID().toString());
                assertEquals(payment.id(), partial.paymentId());
                assertEquals("PARTIALLY_REFUNDED", client.payment(payment.id()).status());
                assertEquals(new BigDecimal("6.75"), client.refund(payment.id()).amount());
                assertEquals("REFUNDED", client.payment(payment.id()).status());
                var page = client.refunds(payment.id(),0,1);
                assertEquals(0, page.totalRefunded().compareTo(BigDecimal.TEN));
                assertEquals(0, page.remainingRefundable().signum());
                assertTrue(page.hasMore());
                assertEquals(partial.id(),client.refunds(payment.id(),1,1).refunds().getFirst().id());
                assertEquals(new BigDecimal("19.00"), client.wallet(source).balance());
                var today = LocalDate.now();
                assertEquals(5, client.transactions(source, "", today.minusDays(1), today.plusDays(1), 0).size());
                client.logout(new Refresh(session.refreshToken()));
            }
        }
    }

    @Test void paymentSchemaRequiresIntentAndDocumentsPagination() throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            var api = request(http, "/v3/api-docs", null);
            var payments = api.at("/paths/~1api~1v1~1payments");
            var post = payments.required("post");
            assertTrue(post.at("/requestBody/required").asBoolean());
            var ref = post.at("/requestBody/content/application~1json/schema/$ref").asText();
            var required = new HashSet<String>();
            api.at(ref.substring(1)).required("required").forEach(field -> required.add(field.asText()));
            assertTrue(required.containsAll(List.of("amount", "sourceWallet", "destinationWallet")));
            var headers = post.required("parameters");
            assertTrue(java.util.stream.StreamSupport.stream(headers.spliterator(), false)
                    .anyMatch(p -> p.path("name").asText().equals("Idempotency-Key")
                            && p.path("in").asText().equals("header") && p.path("required").asBoolean()));
            assertTrue(payments.at("/get/parameters").findValuesAsText("name")
                    .containsAll(List.of("walletId", "page", "size")));
        }
    }

    @Test void developerCheckoutSavesPdf(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws Exception {
        UUID payment=CheckoutExample.run(origin,folder);
        byte[] bytes=java.nio.file.Files.readAllBytes(folder.resolve(payment+".pdf"));
        assertEquals("%PDF",new String(bytes,0,4,java.nio.charset.StandardCharsets.US_ASCII));
    }

    @Test void documentedOperationsExposeTracingAndAccessRules() throws Exception {
        try(var http=HttpClient.newHttpClient()){
            var api=request(http,"/v3/api-docs",null);
            var paths=api.required("paths");
            var routes=paths.fields();
            int count=0;
            while(routes.hasNext()){
                var entry=routes.next();
                if(!entry.getKey().startsWith("/api/v1/")) continue;
                for(var op:entry.getValue()){
                    assertFalse(op.path("summary").asText().isBlank(),entry.getKey());
                    assertTrue(op.required("parameters").findValuesAsText("name").contains("X-Correlation-ID"));
                    boolean open=entry.getKey().matches("/api/v1/auth/(register|login|refresh)");
                    assertEquals(!open,op.path("security").has(0),entry.getKey());
                    count++;
                }
            }
            assertTrue(count>=47);
            assertTrue(api.at("/components/schemas/LocalError/properties").has("error"));
        }
    }
}
