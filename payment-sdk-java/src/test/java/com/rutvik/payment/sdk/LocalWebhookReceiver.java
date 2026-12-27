package com.rutvik.payment.sdk;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Loopback demonstration, used by LivePaymentTest. In a real receiver, persist the event ID
 * and the associated business effect atomically. Never rely on an in-memory set across restarts.
 */
public final class LocalWebhookReceiver implements AutoCloseable {
    private final HttpServer server;
    private final Map<UUID,WebhookVerifier.Event> accepted = new ConcurrentHashMap<>();
    private final AtomicBoolean loseFirstAcknowledgement = new AtomicBoolean(true);
    private final AtomicInteger duplicates = new AtomicInteger();
    private volatile WebhookVerifier verifier;
    private volatile boolean reject;

    public LocalWebhookReceiver(int port, String secret) throws IOException {
        verifier = new WebhookVerifier(secret);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",port),0);
        server.createContext("/events",this::receive);
        server.start();
    }

    public void rotate(String secret) { verifier = new WebhookVerifier(secret); }
    public void reject(boolean value) { reject = value; }
    public int duplicates() { return duplicates.get(); }
    public Collection<WebhookVerifier.Event> events() { return List.copyOf(accepted.values()); }

    private void receive(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!exchange.getRequestMethod().equals("POST")) {
                exchange.sendResponseHeaders(405,-1);
                return;
            }
            byte[] body = exchange.getRequestBody().readNBytes(65537);
            if (body.length>65536) {
                exchange.sendResponseHeaders(413,-1);
                return;
            }
            var headers = exchange.getRequestHeaders();
            try {
                var event = verifier.verify(body, headers.getFirst("Webhook-Timestamp"),
                        headers.getFirst("Webhook-Signature"));
                if (reject) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                if (accepted.putIfAbsent(event.id(),event)==null) {
                    System.out.println("Accepted " + event.type() + " " + event.id());
                } else {
                    duplicates.incrementAndGet();
                }
                // Simulate a temporary failure after processing. The same event must be safe to retry.
                exchange.sendResponseHeaders(loseFirstAcknowledgement.getAndSet(false) ? 503 : 204,-1);
            } catch (SecurityException | IllegalArgumentException invalid) {
                exchange.sendResponseHeaders(401,-1);
            }
        }
    }

    @Override public void close() { server.stop(0); }
}
