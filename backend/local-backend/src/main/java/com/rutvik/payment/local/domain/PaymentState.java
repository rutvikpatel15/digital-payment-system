package com.rutvik.payment.local.domain;

import java.math.BigDecimal;

/** Only local payment states participate in the settlement and refund policies. */
public enum PaymentState {
    PENDING, COMPLETED, FAILED, CANCELLED, PARTIALLY_REFUNDED, REFUNDED;

    public static boolean refundable(Object storedStatus) {
        return COMPLETED.name().equals(storedStatus) || PARTIALLY_REFUNDED.name().equals(storedStatus);
    }

    public static PaymentState afterRefund(BigDecimal captured, BigDecimal refunded) {
        if (refunded.signum() <= 0 || refunded.compareTo(captured) > 0) {
            throw new IllegalArgumentException("Invalid cumulative refund");
        }
        return refunded.compareTo(captured) == 0 ? REFUNDED : PARTIALLY_REFUNDED;
    }
}
