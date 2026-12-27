package com.rutvik.payment.sdk;

import java.time.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class WebhookVerifierTest {
    private final String secret=UUID.randomUUID().toString();
    private final Clock clock=Clock.fixed(Instant.ofEpochSecond(1800000000),ZoneOffset.UTC);
    private final WebhookVerifier verifier=new WebhookVerifier(secret,clock);
    private final String timestamp="1800000000";
    private final UUID id=UUID.randomUUID();
    private final byte[] body="""
            {"id":"%s","version":1,"type":"payment.completed","createdAt":"2026-01-01T00:00:00Z",
             "resourceId":"%s","correlationId":"%s","data":{"amount":2.35,"status":"COMPLETED"}}
            """.formatted(id,id,id).getBytes(UTF_8);

    private String sign(byte[] bytes,String time) throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(UTF_8),"HmacSHA256"));
        mac.update((time+".").getBytes(UTF_8));
        return "v1="+HexFormat.of().formatHex(mac.doFinal(bytes));
    }

    @Test void rawBytesAndStableIdAllowAtomicDeduplication() throws Exception {
        String signature=sign(body,timestamp);
        var processed=new HashSet<UUID>();
        assertTrue(processed.add(verifier.verify(body,timestamp,signature).id()));
        assertFalse(processed.add(verifier.verify(body,timestamp,signature).id()));
        assertEquals(Set.of(id),processed);
        assertThrows(SecurityException.class,() -> verifier.verify(Arrays.copyOf(body,body.length-1),timestamp,signature));
        assertThrows(SecurityException.class,() -> verifier.verify(body,timestamp,"v2=bad"));
        assertThrows(SecurityException.class,() -> verifier.verify(body,null,signature));
    }

    @Test void signedButStaleOrFutureDatedEventsAreRejected() {
        for (String time : List.of("1799999699","1800000301")) {
            assertThrows(SecurityException.class,() -> verifier.verify(body,time,sign(body,time)));
        }
    }

    @Test void authenticatedInvalidBodiesAreRejected() {
        for (String input : List.of("not JSON","{}")) {
            byte[] bytes=input.getBytes(UTF_8);
            assertThrows(IllegalArgumentException.class,() -> verifier.verify(bytes,timestamp,sign(bytes,timestamp)));
        }
        assertThrows(IllegalArgumentException.class,() -> new WebhookVerifier(""));
    }
}
