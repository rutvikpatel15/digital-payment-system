package com.rutvik.payment.sdk;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.security.*;
import java.time.Clock;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Verifies the exact HTTP entity before decoding it. Deduplicate Event.id in the receiver's transaction. */
public final class WebhookVerifier {
    public record Data(BigDecimal amount, String status, UUID paymentId, UUID refundId, BigDecimal refundedAmount) {}
    public record Event(UUID id, String type, int version, String createdAt, UUID resourceId, UUID correlationId, Data data) {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private final SecretKeySpec key;
    private final Clock clock;

    public WebhookVerifier(String secret) { this(secret, Clock.systemUTC()); }

    WebhookVerifier(String secret, Clock clock) {
        if (secret == null || secret.isBlank()) throw new IllegalArgumentException("Missing webhook secret");
        this.key = new SecretKeySpec(secret.getBytes(UTF_8),"HmacSHA256");
        this.clock = clock;
    }

    /**
     * Reject malformed signatures and clock skew over five minutes in either direction.
     * @throws SecurityException if the message cannot be authenticated
     * @throws IllegalArgumentException if the authenticated event is malformed or unsupported
     */
    public Event verify(byte[] body, String timestamp, String signature) {
        if (timestamp == null || !timestamp.matches("[0-9]{1,12}") || signature == null
                || !signature.matches("v1=[0-9a-f]{64}")
                || Math.abs(clock.instant().getEpochSecond()-Long.parseLong(timestamp))>300) {
            throw new SecurityException("Invalid webhook");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update((timestamp+".").getBytes(UTF_8));
            if (!MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(signature.substring(3)))) {
                throw new SecurityException("Invalid webhook");
            }
            Event event=JSON.readValue(body,Event.class);
            if (event==null || event.version()!=1 || event.id()==null || event.type()==null
                    || event.createdAt()==null || event.resourceId()==null || event.correlationId()==null
                    || event.data()==null) throw new IllegalArgumentException("Invalid event");
            return event;
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("HMAC unavailable");
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Malformed event");
        }
    }
}
