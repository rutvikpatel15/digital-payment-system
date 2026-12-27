package com.rutvik.payment.payment;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import static org.mockito.Mockito.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import com.rutvik.payment.payment.controller.PaymentController;
import com.rutvik.payment.payment.dto.PaymentRequest;
import com.rutvik.payment.payment.entity.Payment;
import com.rutvik.payment.payment.repository.PaymentRepository;
import com.rutvik.payment.payment.service.PaymentService;
import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.*;

class PaymentBoundaryTest {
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

    final PaymentRepository repo = mock(PaymentRepository.class);
    final UUID from = UUID.randomUUID(), to = UUID.randomUUID();
    final PaymentRequest request = new PaymentRequest(from, to, BigDecimal.ONE);
    PaymentController api;
    @BeforeEach void setup() throws IOException {
        api = new PaymentController(new PaymentService(repo, start()));
        when(repo.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test void captureReplayAndRefundUseStableWalletKeys() {
        var receipt = UUID.randomUUID();
        body = "{\"id\":\"" + receipt + "\"}";
        var p = api.pay("intent", request);
        assertEquals("POST /api/v1/wallets/transfers", path);
        assertEquals("payment-" + p.getId(), key);
        assertEquals(receipt, p.getTransferId());
        when(repo.findByIdempotencyKey("intent")).thenReturn(Optional.of(p));
        when(repo.lockById(p.getId())).thenReturn(Optional.of(p));
        when(repo.findById(p.getId())).thenReturn(Optional.of(p));
        assertSame(p, api.pay("intent", new PaymentRequest(from, to, new BigDecimal("1.00"))));
        for (var conflict : List.of(new PaymentRequest(to, from, BigDecimal.ONE),
                new PaymentRequest(from, UUID.randomUUID(), BigDecimal.ONE),
                new PaymentRequest(from, to, BigDecimal.TEN))) {
            assertThrows(IllegalArgumentException.class, () -> api.pay("intent", conflict));
        }
        body = "{}";
        assertThrows(IllegalStateException.class, () -> api.refund(p.getId()));
        assertEquals("COMPLETED", p.getStatus());
        var reverse = UUID.randomUUID();
        body = "{\"id\":\"" + reverse + "\"}";
        assertEquals(reverse, api.refund(p.getId()).getRefundTransferId());
        assertEquals("refund-" + p.getId(), key);
        status = 503;
        assertEquals("REFUNDED", api.refund(p.getId()).getStatus());
        assertSame(p, api.get(p.getId()));
    }

    @ParameterizedTest @ValueSource(ints = {200, 204, 400, 503})
    void rejectionAndUncertainResultsRemainDistinct(int code) {
        status = code;
        Class<? extends RuntimeException> error = switch (code) {
            case 400 -> org.springframework.web.client.HttpClientErrorException.class;
            case 503 -> org.springframework.web.client.HttpServerErrorException.class;
            default -> IllegalStateException.class;
        };
        assertThrows(error, () -> api.pay("intent", request));
        verify(repo).save(argThat(p -> p.getStatus().equals(code == 400 ? "FAILED" : "RECONCILIATION_REQUIRED")
                && p.getTransferId() == null));
    }

    @Test void concurrentInsertWinnerMustMatchIntent() {
        var p = new Payment("intent", from, to, BigDecimal.ONE);
        when(repo.findByIdempotencyKey("intent")).thenReturn(Optional.empty(), Optional.of(p));
        doThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate")).when(repo).saveAndFlush(any());
        assertSame(p, api.pay("intent", request));
        assertNull(path);
    }

    @Test void invalidRequestsAndTransitionsDoNotReachWallet() {
        assertThrows(IllegalArgumentException.class, () -> api.pay(null, request));
        assertThrows(IllegalArgumentException.class, () -> api.pay(" ", request));
        assertThrows(IllegalArgumentException.class, () -> api.pay("key", new PaymentRequest(from, from, BigDecimal.ONE)));
        assertThrows(IllegalArgumentException.class, () -> api.get(from));
        assertThrows(IllegalArgumentException.class, () -> api.refund(from));
        when(repo.lockById(from)).thenReturn(Optional.of(new Payment("key", from, to, BigDecimal.ONE)));
        assertThrows(IllegalStateException.class, () -> api.refund(from));
        assertThrows(IllegalArgumentException.class, () -> api.history(from, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> api.history(from, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> api.history(from, 0, 101));
        api.history(from, 2, 100);
        verify(repo).findBySourceWallet(from, PageRequest.of(2, 100, Sort.by("createdAt").descending()));
        assertNull(path);
    }

    @ParameterizedTest @ValueSource(strings = {"0", "-1", "0.001", "100000000000000000.00"})
    void invalidMoneyCannotPassValidation(String value) {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertFalse(validator.validate(new PaymentRequest(from, to, new BigDecimal(value))).isEmpty());
            assertTrue(validator.validate(new PaymentRequest(from, to, new BigDecimal("99999999999999999.99"))).isEmpty());
        }
    }

    @Test void publicErrorsSeparateInvalidInputFromWalletFailure() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(api)
                .setControllerAdvice(new com.rutvik.payment.payment.exception.PaymentExceptionHandler()).build();
        var result = org.springframework.test.web.servlet.result.MockMvcResultMatchers.status();
        var json = org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.error");
        var requestBody = """
                {"sourceWallet":"%s","destinationWallet":"%s","amount":1}
                """.formatted(from, to);
        status = 503;
        for (var intent : List.of(" ", "order")) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/payments")
                    .contentType("application/json").content(requestBody).header("Idempotency-Key", intent))
                    .andExpect(intent.isBlank() ? result.isBadRequest() : result.isServiceUnavailable())
                    .andExpect(json.value(intent.isBlank() ? "Idempotency-Key required" : "Payment processing failed"));
        }
    }
}
