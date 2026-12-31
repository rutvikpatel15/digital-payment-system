package example;

import com.rutvik.payment.sdk.*;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PackagedTest {
    @Test void checkoutFromJar(@TempDir Path output) throws Exception {
        var jar = Path.of(PaymentClient.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertTrue(Files.isSameFile(jar, Path.of(System.getProperty("expected.jar"))));
        String origin = "http://127.0.0.1:" + System.getenv("PAYMENT_FIXTURE_API_PORT");
        try (var client = PaymentClient.builder().baseUrl(origin).build()) {
            assertThrows(IllegalStateException.class, client::me);
            assertThrows(PaymentException.Api.class, () -> client.login(
                    new PaymentClient.Credentials(UUID.randomUUID() + "@example.test", UUID.randomUUID().toString())));
        }
        var id = CheckoutExample.run(origin, output);
        assertTrue(Files.size(output.resolve(id + ".pdf")) > 0);
    }
}
