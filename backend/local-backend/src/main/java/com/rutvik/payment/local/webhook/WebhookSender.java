package com.rutvik.payment.local.webhook;

import com.rutvik.payment.local.webhook.WebhookRetryPolicy.Outcome;
import com.rutvik.payment.local.webhook.WebhookRetryPolicy.Result;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.time.Instant;

/** The worker owns this adapter and its pooled JDK client for the same lifetime. */
final class WebhookSender implements AutoCloseable {
    private final HttpClient http;
    private final WebhookSecurity security;
    private final Duration timeout;

    WebhookSender(WebhookSecurity security, int connect, Duration timeout) {
        this.security = security;
        this.timeout = timeout;
        http=HttpClient.newBuilder().connectTimeout(Duration.ofMillis(Math.clamp(connect,100,10000)))
                .followRedirects(HttpClient.Redirect.NEVER).proxy(HttpClient.Builder.NO_PROXY).build();
    }

    Result send(WebhookOutbox.Job job) {
        try {
            URI uri=security.destination(job.destination());
            long time=Instant.now().getEpochSecond();
            var request=HttpRequest.newBuilder(uri).timeout(timeout)
                    .header("Content-Type","application/json")
                    .header("X-Correlation-ID",job.correlationId().toString())
                    .header("Webhook-Timestamp",Long.toString(time))
                    .header("Webhook-Signature",security.sign(job.subscription(),job.version(),time,job.body()))
                    .POST(HttpRequest.BodyPublishers.ofString(job.body())).build();
            var response=http.send(request,HttpResponse.BodyHandlers.ofInputStream());
            // No receiver-controlled body is stored, logged or buffered to completion.
            try (var ignored=response.body()) {
                int code=response.statusCode();
                if (code>599) return new Result(null,Outcome.INVALID_STATUS,null);
                return new Result(code,Outcome.HTTP,
                        response.headers().firstValue("Retry-After").orElse(null));
            }
        } catch (InterruptedException interrupted) {
            return new Result(null,Outcome.INTERRUPTED,null);
        } catch (HttpTimeoutException timeout) {
            return new Result(null,Outcome.TIMEOUT,null);
        } catch (IOException error) {
            return new Result(null,Outcome.NETWORK,null);
        } catch (IllegalArgumentException denied) {
            return new Result(null,Outcome.BLOCKED,null);
        }
    }

    @Override public void close() { http.close(); }
}
