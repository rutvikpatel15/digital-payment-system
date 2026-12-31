package com.rutvik.payment.sdk;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Objects.requireNonNull;

/** Thread-safe, blocking local v1 client. Close after all concurrent calls finish. */
public final class PaymentClient implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public record Credentials(String email, String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    public record Refresh(String refreshToken) {
        @Override public String toString() { return "Refresh[redacted]"; }
    }

    public record Tokens(String accessToken, String refreshToken, String tokenType, long expiresIn) {
        @Override public String toString() { return "Tokens[redacted]"; }
    }

    public record User(UUID id, String email, String role) {}
    public record Wallet(UUID id, @JsonProperty("owner_id") UUID ownerId, BigDecimal balance, long version) {}

    /** Common request body for a synchronous transfer or an asynchronous payment. */
    public record Movement(UUID sourceWallet, UUID destinationWallet, BigDecimal amount) {
        public Movement {
            if (requireNonNull(sourceWallet).equals(requireNonNull(destinationWallet))) {
                throw new IllegalArgumentException("Wallets must differ");
            }
            validateAmount(amount);
        }
    }

    public record Transfer(UUID id, @JsonProperty("source_wallet") UUID sourceWallet,
                           @JsonProperty("destination_wallet") UUID destinationWallet,
                           BigDecimal amount, @JsonProperty("created_at") String createdAt) {}

    /** Status is the original server string. Transfer ID can be absent before settlement. */
    public record Payment(UUID id, @JsonProperty("source_wallet") UUID sourceWallet,
                          @JsonProperty("destination_wallet") UUID destinationWallet,
                          BigDecimal amount, String status, @JsonProperty("transfer_id") UUID transferId,
                          @JsonProperty("created_at") String createdAt, long version, String statusUrl) {}

    public record Refund(UUID id, @JsonProperty("payment_id") UUID paymentId,
                         @JsonProperty("transfer_id") UUID transferId, BigDecimal amount,
                         String status, @JsonProperty("created_at") String createdAt) {}

    /** A consistent page of successful reversals with totals across all pages. */
    public record RefundPage(BigDecimal originalAmount, BigDecimal totalRefunded, BigDecimal remainingRefundable,
                             int page, int size, boolean hasMore, List<Refund> refunds) {}

    public RefundPage refunds(UUID id, int page, int size) {
        return get(path(id) + "/refunds?" + page(page, size), RefundPage.class);
    }

    /** Signed ledger amount for the queried wallet. */
    public record Transaction(@JsonProperty("operation_id") UUID operationId,
                              @JsonProperty("created_at") String createdAt, BigDecimal amount) {}

    private final HttpClient http;
    private final String root;
    private final String token;
    private final Duration timeout;
    private final int retries;

    private PaymentClient(Builder b) {
        URI url = URI.create(b.baseUrl);
        boolean local = Set.of("localhost", "127.0.0.1", "[::1]").contains(String.valueOf(url.getHost()));
        if (url.getHost() == null || url.getUserInfo() != null || url.getRawQuery() != null
                || url.getFragment() != null || !Set.of("", "/").contains(url.getPath())
                || !("https".equals(url.getScheme()) || local && "http".equals(url.getScheme()))) {
            throw new IllegalArgumentException("Expected HTTPS origin or loopback HTTP origin");
        }
        root = url.resolve("/api/v1/").toString();
        token = b.token;
        timeout = b.timeout;
        retries = b.retries;
        http = HttpClient.newBuilder().connectTimeout(b.connect)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public static Builder builder() { return new Builder(); }

    /** Configure once per identity. No refresh or credential storage occurs implicitly. */
    public static final class Builder {
        private String baseUrl = "http://localhost:8181";
        private String token;
        private Duration connect = Duration.ofSeconds(3);
        private Duration timeout = Duration.ofSeconds(10);
        private int retries = 2;

        private Builder() {}

        public Builder baseUrl(String origin) { baseUrl = requireNonNull(origin); return this; }
        public Builder accessToken(String value) {
            token = header(value, Integer.MAX_VALUE);
            return this;
        }
        public Builder connectTimeout(Duration value) { connect = positive(value); return this; }
        public Builder requestTimeout(Duration value) { timeout = positive(value); return this; }

        private static Duration positive(Duration value) {
            if (!value.isPositive()) throw new IllegalArgumentException("Timeout must be positive");
            return value;
        }

        /** Additional attempts after the initial request, from zero to four. */
        public Builder maxRetries(int value) {
            if (value < 0 || value > 4) throw new IllegalArgumentException("Expected 0..4 retries");
            retries = value;
            return this;
        }

        public PaymentClient build() { return new PaymentClient(this); }
    }

    /** Exchange credentials for tokens. Build an authenticated client with the returned access token. */
    public Tokens login(Credentials credentials) { return auth("login", credentials); }
    public Tokens register(Credentials credentials) { return auth("register", credentials); }
    public Tokens refresh(Refresh refresh) { return auth("refresh", refresh); }

    private Tokens auth(String action, Object body) {
        return decode(send("auth/" + action, requireNonNull(body), null, Operation.AUTH), Tokens.class);
    }

    public void logout(Refresh refresh) { send("auth/logout", requireNonNull(refresh), null, Operation.WRITE); }
    public User me() { return get("auth/me", User.class); }
    public Wallet wallet(UUID id) { return get("wallets/" + requireNonNull(id), Wallet.class); }

    /** Synchronous direct transfer. Reuse the same key for manual replay. */
    public Transfer transfer(Movement movement, String key) {
        return decode(send("wallets/transfers", requireNonNull(movement), header(key, 248), Operation.WRITE),
                Transfer.class);
    }

    /** Submission can return PENDING. Replays use the same serialized body and key. */
    public Payment createPayment(Movement movement, String key) {
        return decode(send("payments", requireNonNull(movement), header(key, 255), Operation.SUBMIT), Payment.class);
    }

    /** Read the current state of an accepted submission. Bound polling by a caller deadline. */
    public Payment payment(UUID id) { return get(path(id), Payment.class); }
    /** Request cancellation while pending. Settlement may win the race. */
    public Payment cancel(UUID id) { return decode(send(path(id) + "/cancel", null, null, Operation.WRITE), Payment.class); }

    /** Reverse the remaining amount, including after earlier partial refunds. */
    public Refund refund(UUID id) {
        return decode(send(path(id) + "/refund", null, null, Operation.WRITE), Refund.class);
    }

    /** Reverse a positive part of the capture. Use a distinct key for each intended refund. */
    public Refund refund(UUID id, BigDecimal amount, String key) {
        validateAmount(amount);
        return decode(send(path(id) + "/refund?amount=" + amount.toPlainString(), null,
                header(key, 120), Operation.WRITE), Refund.class);
    }

    /** Returns the original PDF bytes. */
    public byte[] receipt(UUID id) {
        byte[] bytes = send(path(id) + "/document", null, null, Operation.READ);
        if (bytes.length < 5 || !new String(bytes, 0, 5, UTF_8).equals("%PDF-")) {
            throw new PaymentException.Protocol();
        }
        return bytes;
    }

    /** Zero-based outgoing payment page, size 1..100. */
    public List<Payment> payments(UUID wallet, int page, int size) {
        return List.of(get("payments?walletId=" + requireNonNull(wallet) + "&" + page(page, size), Payment[].class));
    }

    public List<Transfer> transfers(UUID wallet, int page, int size) {
        return List.of(get("wallets/" + requireNonNull(wallet) + "/transfers?" + page(page, size),
                Transfer[].class));
    }

    /** Zero-based pages of up to 25 signed entries. Both dates are inclusive. */
    public List<Transaction> transactions(UUID wallet, String query, LocalDate from, LocalDate to, int page) {
        if (page < 0 || from.isAfter(to)) throw new IllegalArgumentException("Invalid range or page");
        return List.of(get("transactions?walletId=" + requireNonNull(wallet) + "&query="
                + URLEncoder.encode(query, UTF_8) + "&from=" + from + "&to=" + to + "&page=" + page,
                Transaction[].class));
    }

    private static String path(UUID id) { return "payments/" + requireNonNull(id); }

    private static String page(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid pagination");
        }
        return "page=" + page + "&size=" + size;
    }

    private static void validateAmount(BigDecimal amount) {
        if (amount.signum() <= 0 || amount.scale() > 2 || (long) amount.precision() - amount.scale() > 17) {
            throw new IllegalArgumentException("Expected positive numeric(19,2)");
        }
    }

    private static String header(String value, int limit) {
        if (value == null || value.isEmpty() || value.length() > limit
                || !value.chars().allMatch(c -> c >= 33 && c <= 126)) {
            throw new IllegalArgumentException("Expected nonempty visible ASCII header without spaces");
        }
        return value;
    }

    private <T> T get(String path, Class<T> type) {
        return decode(send(path, null, null, Operation.READ), type);
    }

    private static <T> T decode(byte[] bytes, Class<T> type) {
        try {
            T result = JSON.readValue(bytes, type);
            if (result == null) throw new PaymentException.Protocol();
            return result;
        } catch (IOException invalid) {
            throw new PaymentException.Protocol();
        }
    }

    public record WebhookEndpoint(String destination) {}
    public record WebhookState(boolean enabled) {}
    public record Subscription(UUID id, String destination, boolean enabled, String createdAt) {}
    /** Store the signing secret securely. Subscription listings never return it. */
    public record Issued(Subscription subscription, String secret) {
        @Override public String toString() { return "Issued[redacted]"; }
    }
    public record Delivery(UUID id, UUID eventId, String type, String status, int attempts,
                           String createdAt, String dueAt) {}
    public record Attempt(int attempt, String outcome, Integer httpStatus, String startedAt, String finishedAt) {}

    private static String hook(UUID id) { return "webhooks/" + requireNonNull(id); }

    /** Register a destination selected from the server allowlist. */
    public Issued registerWebhook(WebhookEndpoint endpoint) {
        return decode(send("webhooks", requireNonNull(endpoint), null, Operation.WRITE), Issued.class);
    }

    /** List subscriptions for the authenticated account. */
    public List<Subscription> webhooks(int page, int size) {
        return List.of(get("webhooks?" + page(page,size), Subscription[].class));
    }

    /** Replace a URL and issue a fresh secret, even when the URL is unchanged. */
    public Issued updateWebhook(UUID id, WebhookEndpoint endpoint) {
        return decode(send(hook(id), requireNonNull(endpoint), null, Operation.PUT), Issued.class);
    }

    /** Rotate the signing secret without changing the URL. */
    /** Replace the signing secret. Save the returned secret securely before discarding this response. */
    public Issued rotateWebhook(UUID id) {
        return decode(send(hook(id) + "/rotate", null, null, Operation.WRITE), Issued.class);
    }

    /** Pause or resume delivery. Events during a pause are not backfilled. */
    public Subscription enableWebhook(UUID id, boolean enabled) {
        return decode(send(hook(id) + "/state", new WebhookState(enabled), null, Operation.PUT), Subscription.class);
    }

    /** Remove the destination and its delivery history. */
    public void deleteWebhook(UUID id) { send(hook(id), null, null, Operation.DELETE); }

    /** Set failed to true to list only dead letters. */
    public List<Delivery> deliveries(UUID id, boolean failed, int page, int size) {
        return List.of(get(hook(id) + "/deliveries?failed=" + failed + "&" + page(page,size), Delivery[].class));
    }

    /** Inspect metadata for individual attempts, most recent first. */
    public List<Attempt> attempts(UUID id, UUID delivery, int page, int size) {
        return List.of(get(hook(id) + "/deliveries/" + requireNonNull(delivery) + "/attempts?" + page(page,size),
                Attempt[].class));
    }

    /** Requeue an eligible dead letter without changing its signed event identity. */
    public void retryWebhook(UUID id, UUID delivery) {
        send(hook(id) + "/deliveries/" + requireNonNull(delivery) + "/retry", null, null, Operation.WRITE);
    }

    private enum Operation { READ, AUTH, WRITE, SUBMIT, PUT, DELETE }

    private byte[] send(String path, Object body, String key, Operation operation) {
        boolean retry = operation == Operation.READ || (operation == Operation.SUBMIT && key != null);
        UUID requestId = UUID.randomUUID();
        var builder = HttpRequest.newBuilder(URI.create(root + path)).timeout(timeout)
                .header("X-Correlation-ID", requestId.toString());
        if (operation != Operation.AUTH) {
            if (token == null) throw new IllegalStateException("Access token required");
            builder.header("Authorization", "Bearer " + token);
        }
        if (key != null) builder.header("Idempotency-Key", key);
        if (operation == Operation.DELETE) builder.DELETE();
        else if (operation != Operation.READ) {
            if (body == null) builder.POST(HttpRequest.BodyPublishers.noBody());
            else {
                try {
                    builder.header("Content-Type", "application/json")
                            .method(operation == Operation.PUT ? "PUT" : "POST",
                                    HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body)));
                } catch (IOException invalid) {
                    throw new PaymentException.Protocol();
                }
            }
        }
        var request = builder.build();
        try {
            for (int attempt = 0; ; attempt++) {
                boolean last = !retry || attempt >= retries;
                try {
                    var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                    int status = response.statusCode();
                    if (status >= 200 && status < 300) return response.body();
                    if (last || !Set.of(502, 503, 504).contains(status)
                            || response.headers().firstValue("Retry-After").isPresent()) {
                        throw new PaymentException.Api(status, requestId);
                    }
                } catch (IOException failure) {
                    if (last || failure instanceof javax.net.ssl.SSLException) {
                        throw new PaymentException.Transport(failure);
                    }
                }
                Thread.sleep(ThreadLocalRandom.current().nextLong(1, (100L << attempt) + 1));
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new PaymentException.Transport(interrupted);
        }
    }

    @Override public void close() { http.close(); }
}
