package example;

import com.rutvik.payment.sdk.*;
import com.rutvik.payment.sdk.PaymentClient.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;

@Configuration(proxyBeanMethods=false)
@Import({PaymentIntegration.Orders.class, PaymentIntegration.Events.class})
public class PaymentIntegration {
    @Bean(destroyMethod="close")
    PaymentClient paymentClient(@Value("${payments.origin}") String origin,
                                @Value("${payments.token}") String token) {
        return PaymentClient.builder().baseUrl(origin).accessToken(token)
                .connectTimeout(Duration.ofSeconds(3)).requestTimeout(Duration.ofSeconds(10))
                .maxRetries(1).build();
    }

    @Service
    public static class Orders {
        private final PaymentClient client;
        public Orders(PaymentClient client) { this.client=client; }

        // Persist orderKey before submitting. A transport failure can follow a committed write.
        public Payment submit(String orderKey, UUID from, UUID to, BigDecimal amount) {
            try {
                return client.createPayment(new Movement(from,to,amount),orderKey);
            } catch (PaymentException.Api error) {
                throw new IllegalStateException("Payment HTTP "+error.status()+" request "+error.requestId(),error);
            }
        }
        public Payment status(UUID id) { return client.payment(id); }
        public Refund refund(UUID id, BigDecimal amount, String reversalKey) {
            return client.refund(id,amount,reversalKey);
        }
        public Refund remaining(UUID id) { return client.refund(id); }
    }

    @RestController
    public static class Events {
        private final WebhookVerifier verifier;
        // Demonstration only. Use a durable inbox and commit business effects atomically.
        private final Map<UUID,WebhookVerifier.Event> inbox=new ConcurrentHashMap<>();
        public Events(@Value("${payments.signing-secret}") String secret) {
            verifier=new WebhookVerifier(secret);
        }
        @PostMapping("/events")
        public ResponseEntity<Void> receive(@RequestBody byte[] bytes,
                @RequestHeader("Webhook-Timestamp") String timestamp,
                @RequestHeader("Webhook-Signature") String signature) {
            try {
                var event=verifier.verify(bytes,timestamp,signature);
                inbox.putIfAbsent(event.id(),event);
                return ResponseEntity.noContent().build();
            } catch (SecurityException invalid) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            } catch (IllegalArgumentException malformed) {
                return ResponseEntity.badRequest().build();
            }
        }
    }
}
