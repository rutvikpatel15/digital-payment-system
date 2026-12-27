package com.rutvik.payment.local.webhook;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/** A cycle is one initial attempt plus its automatic retries. */
final class WebhookRetryPolicy {
    private WebhookRetryPolicy() {}

    enum Outcome { HTTP, BLOCKED, INVALID_STATUS, INTERRUPTED, TIMEOUT, NETWORK }
    enum Decision { DELIVERED, RETRY, DEAD_LETTER }

    record Result(Integer code, Outcome outcome, String retryAfter) {
        boolean success() { return code != null && code >= 200 && code < 300; }

        Decision decide(int cycle, int maximum) {
            if (success()) return Decision.DELIVERED;
            boolean transientFailure = switch (outcome) {
                case HTTP -> code == 408 || code == 429 || code >= 500;
                case INTERRUPTED, TIMEOUT, NETWORK -> true;
                case BLOCKED, INVALID_STATUS -> false;
            };
            return transientFailure && cycle < maximum ? Decision.RETRY : Decision.DEAD_LETTER;
        }
    }

    static long backoff(int cycle, String hint) {
        long base=Math.min(300000L,1000L << (cycle-1));
        long delay=base+ThreadLocalRandom.current().nextLong(base/2+1);
        if (hint==null) return delay;
        try {
            long seconds=hint.matches("[0-9]+") ? Long.parseLong(hint) :
                    Duration.between(Instant.now(),ZonedDateTime.parse(hint,DateTimeFormatter.RFC_1123_DATE_TIME)
                            .toInstant()).getSeconds()+1;
            return Math.max(delay,Math.clamp(seconds,0L,86400L)*1000);
        } catch (DateTimeException | NumberFormatException invalid) { return delay; }
    }
}
