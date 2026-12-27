package com.rutvik.payment.sdk;

import java.util.UUID;

/** Base failure. Messages omit request headers, credentials and raw response bodies. */
public class PaymentException extends RuntimeException {
    private PaymentException(String message) {
        super(message);
    }

    /** The server returned a non-success HTTP response. */
    public static final class Api extends PaymentException {
        private final int status;

        private final UUID requestId;

        Api(int status, UUID requestId) {
            super("Payment API returned HTTP " + status);
            this.status = status;
            this.requestId = requestId;
        }

        /** The X-Correlation-ID sent on every attempt of this SDK call. */
        public UUID requestId() { return requestId; }

        public int status() {
            return status;
        }
    }

    /** Network error or interruption. The server may already have processed a write. */
    public static final class Transport extends PaymentException {
        Transport(Exception cause) {
            super("Payment transport failed (" + cause.getClass().getSimpleName() + ")");
        }
    }

    /** A successful response did not match the expected representation. */
    public static final class Protocol extends PaymentException {
        Protocol() {
            super("Unexpected payment API response");
        }
    }
}
