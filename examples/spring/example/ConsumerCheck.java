package example;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.TestPropertySource;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@SpringJUnitConfig(PaymentIntegration.class)
@TestPropertySource(properties={"payments.origin=http://127.0.0.1:${PAYMENT_FIXTURE_API_PORT}",
        "payments.token=${EXAMPLE_TOKEN}", "payments.signing-secret=${EXAMPLE_SIGNING_SECRET}"})
@EnabledIfEnvironmentVariable(named="EXAMPLE_WALLET",matches="[0-9a-f-]{36}")
class ConsumerCheck {
    @Autowired PaymentIntegration.Orders orders;
    @Autowired PaymentIntegration.Events receiver;

    @Test @Timeout(40) void checkoutAndRefund() throws Exception {
        var source=UUID.fromString(System.getenv("EXAMPLE_WALLET"));
        var target=UUID.fromString(System.getenv("EXAMPLE_RECIPIENT"));
        String key=UUID.randomUUID().toString();
        var payment=orders.submit(key,source,target,BigDecimal.TEN);
        assertEquals(payment.id(),orders.submit(key,source,target,BigDecimal.TEN).id());
        org.awaitility.Awaitility.await().atMost(20,TimeUnit.SECONDS)
            .until(()->orders.status(payment.id()).status().equals("COMPLETED"));
        assertEquals(0,orders.refund(payment.id(),BigDecimal.ONE,key+"-partial").amount().compareTo(BigDecimal.ONE));
        assertEquals(0,orders.remaining(payment.id()).amount().compareTo(new BigDecimal("9.00")));
        assertEquals("REFUNDED",orders.status(payment.id()).status());
    }

    @Test void acceptSignedReplay() throws Exception {
        String timestamp=Long.toString(java.time.Instant.now().getEpochSecond());
        var id=UUID.randomUUID();
        var body="""
                {"id":"%1$s","resourceId":"%1$s","correlationId":"%1$s","version":1,
                "type":"payment.completed","createdAt":"2026-01-01T00:00:00Z","data":{}}
                """.formatted(id);
        var mac=javax.crypto.Mac.getInstance("HmacSHA256");
        var utf8=java.nio.charset.StandardCharsets.UTF_8;
        mac.init(new javax.crypto.spec.SecretKeySpec(System.getenv("EXAMPLE_SIGNING_SECRET").getBytes(utf8),"HmacSHA256"));
        String signature="v1="+java.util.HexFormat.of().formatHex(mac.doFinal((timestamp+"."+body).getBytes(utf8)));
        var mvc=standaloneSetup(receiver).build();
        for(int i=0;i<2;i++) mvc.perform(post("/events").content(body)
                .header("Webhook-Timestamp",timestamp).header("Webhook-Signature",signature))
                .andExpect(status().isNoContent());
    }

    @Test void rejectUnsignedEvent() throws Exception {
        standaloneSetup(receiver).build().perform(post("/events").content("{}")
                .header("Webhook-Timestamp","0").header("Webhook-Signature","invalid"))
                .andExpect(status().isUnauthorized());
    }
}
