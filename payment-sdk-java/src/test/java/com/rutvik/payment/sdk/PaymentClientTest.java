package com.rutvik.payment.sdk;

import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import static com.rutvik.payment.sdk.PaymentClient.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class PaymentClientTest {
    record Call(String method, String uri, String key, String auth, String body) {}
    record Reply(int code, String body) {}

    private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final List<UUID> requestIds = new CopyOnWriteArrayList<>();
    private final UUID id = UUID.randomUUID();
    private final Movement movement = new Movement(id, UUID.randomUUID(), new BigDecimal("2.30"));
    private HttpServer server;
    private PaymentClient client;
    private final CountDownLatch release = new CountDownLatch(1);
    private volatile boolean holdResponse;

    private Builder configured() {
        return builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .accessToken("synthetic").connectTimeout(Duration.ofSeconds(2));
    }

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                requestIds.add(UUID.fromString(headers.getFirst("X-Correlation-ID")));
                calls.add(new Call(exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                        headers.getFirst("Idempotency-Key"), headers.getFirst("Authorization"),
                        new String(exchange.getRequestBody().readAllBytes(), UTF_8)));
                if (holdResponse) {
                    try { release.await(5, TimeUnit.SECONDS); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                }
                var reply = replies.poll();
                if (reply == null) reply = new Reply(500, "");
                byte[] bytes = reply.body.getBytes(UTF_8);
                exchange.sendResponseHeaders(reply.code, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        client = configured().build();
    }

    @AfterEach void finish() {
        release.countDown();
        client.close();
        server.stop(0);
    }

    private void ok(String body) { replies.add(new Reply(200, body)); }

    @Test void keyedSubmissionReusesExactBodyAndHeaders() {
        replies.add(new Reply(503, ""));
        replies.add(new Reply(202, """
                {"id":"%s","source_wallet":"%s","amount":2.30,"status":"PENDING","extra":1}
                """.formatted(id, id)));
        var payment = client.createPayment(movement, "order-1");
        assertEquals(id, payment.sourceWallet());
        assertEquals(movement.amount(), payment.amount());
        assertEquals("PENDING", payment.status());
        assertEquals(2, calls.size());
        assertEquals(calls.getFirst(), calls.getLast());
        assertEquals(requestIds.getFirst(),requestIds.getLast());
        assertEquals(new Call("POST", "/api/v1/payments", "order-1", "Bearer synthetic",
                """
                {"sourceWallet":"%s","destinationWallet":"%s","amount":2.30}""".formatted(id, movement.destinationWallet())),
                calls.getFirst());
    }

    @Test void noRetryForConflictsOrOtherWrites() {
        replies.add(new Reply(400, "Idempotency key reused"));
        assertEquals(400, assertThrows(PaymentException.Api.class,
                () -> client.createPayment(movement, "used")).status());
        for (int i = 0; i < 4; i++) replies.add(new Reply(502, ""));
        assertThrows(PaymentException.Api.class, () -> client.transfer(movement, "direct"));
        assertThrows(PaymentException.Api.class, () -> client.cancel(id));
        assertThrows(PaymentException.Api.class, () -> client.refund(id));
        assertThrows(PaymentException.Api.class, () -> client.login(new Credentials("a", "b")));
        assertEquals(5, calls.size());
    }

    @Test void readsStopAtBoundAndDoNotRetryExpiredTokens() {
        for (int i = 0; i < 3; i++) replies.add(new Reply(504, ""));
        assertEquals(504, assertThrows(PaymentException.Api.class, () -> client.payment(id)).status());
        assertEquals(3, calls.size());
        replies.add(new Reply(401, "private"));
        var failure = assertThrows(PaymentException.Api.class, client::me);
        assertEquals(401, failure.status());
        assertEquals(requestIds.getLast(), failure.requestId());
        assertFalse(failure.getMessage().contains("private"));
        assertEquals(4, calls.size());
    }

    @Test void requestTimeout() {
        holdResponse = true;
        try (var fast = configured().requestTimeout(Duration.ofMillis(40)).maxRetries(0).build()) {
            assertThrows(PaymentException.Transport.class, () -> fast.wallet(id));
        }
    }

    @Test void authAndWallet() {
        var credentials = new Credentials("demo@example.invalid", "synthetic");
        for (int i = 0; i < 3; i++) ok("""
                {"accessToken":"sample","refreshToken":"example","tokenType":"Bearer","expiresIn":900}
                """);
        assertEquals(900, client.register(credentials).expiresIn());
        var refresh = new Refresh(client.login(credentials).refreshToken());
        assertEquals("sample", client.refresh(refresh).accessToken());
        assertTrue(calls.stream().allMatch(c -> c.auth == null));
        assertFalse(credentials.toString().contains("synthetic"));
        assertFalse(refresh.toString().contains("example"));
        ok("""
                {"owner_id":"%s","balance":10.02}
                """.formatted(id));
        assertEquals(new BigDecimal("10.02"), client.wallet(id).balance());
        ok("");
        client.logout(refresh);
        assertEquals("/api/v1/auth/logout", calls.getLast().uri);
        assertEquals("Bearer synthetic", calls.getLast().auth);
    }

    @Test void refundAndReceiptContracts() {
        String result = """
                {"payment_id":"%s","amount":1.10,"status":"COMPLETED"}
                """.formatted(id);
        ok(result);
        ok(result);
        assertEquals(id, client.refund(id, new BigDecimal("1.10"), "part").paymentId());
        assertEquals("/api/v1/payments/" + id + "/refund?amount=1.10", calls.getFirst().uri);
        assertEquals("part", calls.getFirst().key);
        assertEquals("COMPLETED", client.refund(id).status());
        assertEquals("/api/v1/payments/" + id + "/refund", calls.getLast().uri);
        assertNull(calls.getLast().key);
        ok("%PDF-1.4");
        assertArrayEquals("%PDF-1.4".getBytes(UTF_8), client.receipt(id));
        assertEquals("/api/v1/payments/" + id + "/document", calls.getLast().uri);
        ok("<html>");
        assertThrows(PaymentException.Protocol.class, () -> client.receipt(id));
        ok("bad json");
        assertThrows(PaymentException.Protocol.class, () -> client.wallet(id));
    }

    @Test void arrayPaginationAndEncodedFilter() {
        ok("[]");
        ok("[]");
        ok("""
                [{"operation_id":"%s","amount":-2.30}]
                """.formatted(id));
        assertTrue(client.payments(id, 2, 10).isEmpty());
        assertEquals("/api/v1/payments?walletId=" + id + "&page=2&size=10", calls.getLast().uri);
        assertTrue(client.transfers(id, 1, 30).isEmpty());
        assertEquals("/api/v1/wallets/" + id + "/transfers?page=1&size=30", calls.getLast().uri);
        var day = LocalDate.of(2026, 1, 1);
        assertEquals(id, client.transactions(id, "a&b", day, day, 0).getFirst().operationId());
        assertTrue(calls.getLast().uri.endsWith("&query=a%26b&from=2026-01-01&to=2026-01-01&page=0"));
    }

    @Test void invalidInputNeverSent() {
        assertThrows(IllegalArgumentException.class, () -> builder().baseUrl("http://example.invalid").build());
        assertThrows(IllegalArgumentException.class, () -> builder().requestTimeout(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> builder().maxRetries(5));
        assertThrows(IllegalArgumentException.class, () -> client.payments(id, 0, 101));
        assertThrows(IllegalArgumentException.class, () -> client.transfer(movement, " "));
        assertThrows(IllegalArgumentException.class, () -> client.refund(id, BigDecimal.ONE, "a".repeat(121)));
        assertThrows(IllegalArgumentException.class, () -> client.refund(id, new BigDecimal("0.001"), "a"));
        assertThrows(IllegalArgumentException.class, () -> new Movement(id, id, BigDecimal.ONE));
        assertTrue(calls.isEmpty());
    }

    @Test void emptyNullAndWrongShapeAreProtocolFailures() {
        for (String response : List.of("", "null", "[]")) {
            ok(response);
            assertThrows(PaymentException.Protocol.class, () -> client.wallet(id));
        }
        assertEquals(3, calls.size());
    }

    @Test @Timeout(15) void concurrentReadsHaveIndependentCorrelationIds() throws Exception {
        var gate = new CyclicBarrier(4);
        try (var pool = Executors.newFixedThreadPool(4)) {
            List<Future<Wallet>> reads = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                ok("{\"id\":\"" + id + "\",\"balance\":2.30}");
                reads.add(pool.submit(() -> {
                    gate.await(5, TimeUnit.SECONDS);
                    return client.wallet(id);
                }));
            }
            for (var read : reads) {
                var wallet = read.get(5, TimeUnit.SECONDS);
                assertEquals(id, wallet.id());
                assertEquals(new BigDecimal("2.30"), wallet.balance());
            }
        }
        assertEquals(4, calls.size());
        assertEquals(4, new HashSet<>(requestIds).size());
        assertTrue(calls.stream().allMatch(c -> "Bearer synthetic".equals(c.auth())));
    }
}
