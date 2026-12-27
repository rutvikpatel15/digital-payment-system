package com.rutvik.payment.local.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Payment and transfer intent. Database scale does not determine monetary identity. */
public record Movement(UUID source, UUID destination, BigDecimal amount) {
    public void requireDistinctWallets() {
        if (source.equals(destination)) throw new IllegalArgumentException("Wallets must differ");
    }

    public void requireSameIntent(Movement prior) {
        if (!source.equals(prior.source) || !destination.equals(prior.destination)
                || amount.compareTo(prior.amount) != 0) {
            throw new IdempotencyConflict();
        }
    }

    public Movement reversed(BigDecimal value) {
        return new Movement(destination, source, value);
    }

    /** Remains a 400 through the existing argument-error mapping. */
    public static final class IdempotencyConflict extends IllegalArgumentException {
        public IdempotencyConflict() { super("Idempotency key reused"); }
    }
}
