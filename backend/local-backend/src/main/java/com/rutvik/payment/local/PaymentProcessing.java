package com.rutvik.payment.local;

import com.rutvik.payment.local.domain.Movement;
import com.rutvik.payment.local.domain.PaymentState;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Runs inside WalletService's transaction. Only pre-posting policy declines are recoverable. */
final class PaymentProcessing {
    private final PaymentRepository payments;

    PaymentProcessing(PaymentRepository payments) {
        this.payments = payments;
    }

    static Movement movement(Map<String,Object> row) {
        return new Movement((UUID) row.get("source_wallet"), (UUID) row.get("destination_wallet"),
                (BigDecimal) row.get("amount"));
    }

    static void requireKey(String key) {
        if (key == null || key.isBlank() || key.length() > 255) {
            throw new IllegalArgumentException("Valid Idempotency-Key required");
        }
    }

    Map<String,Object> submit(Movement intent, String key) {
        var prior = payments.paymentForKey(key);
        Map<String,Object> row;
        if (prior.isPresent()) {
            row = prior.get();
            intent.requireSameIntent(movement(row));
        } else {
            UUID id = UUID.randomUUID();
            row = payments.insertPayment(id, key, intent);
            payments.enqueue(id, "payment.request", intent.source());
        }
        row.put("statusUrl", "/api/v1/payments/" + row.get("id"));
        return row;
    }

    void lockIntent(Movement intent, String key) {
        MoneyPolicy.requireAmount(intent.amount());
        requireKey(key);
        payments.lockKey(key);
        intent.requireDistinctWallets();
    }

    Map<String,Object> transfer(Movement intent, String key) {
        lockIntent(intent, key);
        var prior = payments.transferForKey(key);
        if (prior.isPresent()) {
            intent.requireSameIntent(movement(prior.get()));
            return prior.get();
        }
        var funds = payments.lockFunds(intent.source(), intent.destination());
        MoneyPolicy.authorize(intent.amount(), funds.balance(), funds.spent(), funds.dailyLimit());
        UUID operation = UUID.randomUUID();
        payments.post(operation, key, intent.source(), intent.destination(), intent.amount());
        payments.enqueue(operation, "wallet.transfer.completed", intent.source());
        return payments.transfer(operation);
    }

    String settle(UUID id) {
        var payment = payments.lock(id);
        Object status = payment.get("status");
        // Terminal redeliveries historically return the stored status verbatim.
        if (!PaymentState.PENDING.name().equals(status)) return "payment." + status;
        try {
            var posted = transfer(movement(payment), "payment-" + id);
            payments.complete(id, (UUID) posted.get("id"));
            return "payment.completed";
        } catch (MoneyPolicy.Declined decline) {
            payments.decline(id);
            return "payment.failed";
        }
    }

    Map<String,Object> refund(UUID id, Map<String,Object> locked, BigDecimal amount, String requestKey) {
        if (amount != null && (requestKey == null || requestKey.isBlank() || requestKey.length() > 120)) {
            throw new IllegalArgumentException("Partial refund requires Idempotency-Key");
        }
        String key = amount == null ? "remaining" : "partial-" + requestKey;
        var existing = payments.refundForKey(id, key);
        // A prior successful reversal must still replay after the payment becomes REFUNDED.
        if (existing.isPresent()) {
            var prior = existing.get();
            if (amount != null && amount.compareTo((BigDecimal) prior.get("amount")) != 0) {
                throw new IllegalArgumentException("Key reused with changed amount");
            }
            return prior;
        }
        if (!PaymentState.refundable(locked.get("status"))) throw new IllegalStateException("Payment not refundable");
        Movement original = movement(locked);
        BigDecimal reversed = payments.refunded(id);
        BigDecimal value = MoneyPolicy.refund(original.amount(), reversed, amount);
        PaymentState next = PaymentState.afterRefund(original.amount(), reversed.add(value));
        UUID refund = UUID.randomUUID();
        var reversal = transfer(original.reversed(value), "refund-" + refund);
        return payments.recordRefund(id, refund, (UUID) reversal.get("id"), value, key, next);
    }
}
