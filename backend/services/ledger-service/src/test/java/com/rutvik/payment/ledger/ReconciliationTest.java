package com.rutvik.payment.ledger;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import static org.mockito.Mockito.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import com.rutvik.payment.ledger.controller.LedgerController;
import com.rutvik.payment.ledger.repository.ReconciliationRepository;
import com.rutvik.payment.ledger.service.LedgerService;
import org.springframework.data.domain.*;

class ReconciliationTest {
    HttpServer server;
    volatile String body = "{}";
    volatile int status = 200;
    volatile String path, key;
    String start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                path = exchange.getRequestMethod() + " " + exchange.getRequestURI();
                key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
                var bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
    @AfterEach void close() { if (server != null) server.stop(0); }

    @Test void mismatchIsRecordedButUnavailableResultIsNot() throws IOException {
        var repo = mock(ReconciliationRepository.class);
        when(repo.save(any())).thenAnswer(call -> call.getArgument(0));
        var api = new LedgerController(new LedgerService(repo, start()));
        var id = UUID.randomUUID();
        body = "{\"reconciled\":false}";
        var run = api.reconcile(id);
        assertFalse(run.isReconciled());
        assertEquals(id, run.getWalletId());
        assertEquals("GET /api/v1/wallets/" + id + "/reconciliation", path);
        status = 204;
        assertThrows(IllegalStateException.class, () -> api.reconcile(id));
        verify(repo, times(1)).save(any());
        assertThrows(IllegalArgumentException.class, () -> api.history(id, -1));
        api.history(id, 1);
        verify(repo).findByWalletId(id, PageRequest.of(1, 20, Sort.by("checkedAt").descending()));
    }
}
