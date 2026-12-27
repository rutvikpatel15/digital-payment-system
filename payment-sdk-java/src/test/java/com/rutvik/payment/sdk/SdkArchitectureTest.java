package com.rutvik.payment.sdk;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SdkArchitectureTest {
    @Test void sdkBytecodeDoesNotReferenceSpringOrServerClasses() throws Exception {
        var directory = Path.of(PaymentClient.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var buffer = new StringWriter();
        var output = new PrintWriter(buffer);
        int result = ToolProvider.findFirst("jdeps").orElseThrow().run(output,output,
                "--ignore-missing-deps","-verbose:class","-filter:none",directory.toString());
        String dependencies = buffer.toString();
        assertEquals(0,result,dependencies);
        assertTrue(dependencies.contains("java.net.http.HttpClient"));
        assertFalse(dependencies.contains("org.springframework."));
        assertFalse(dependencies.contains("com.rutvik.payment.local."));
    }
}
