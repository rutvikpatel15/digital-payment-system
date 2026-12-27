package com.rutvik.payment.local;

import com.rutvik.payment.local.domain.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PaymentPolicyTest {
    @Test void replayIdentityUsesBothWalletsAndNumericAmount() {
        UUID from = UUID.randomUUID(), to = UUID.randomUUID();
        var transfer = new Movement(from, to, BigDecimal.ONE);
        transfer.requireSameIntent(new Movement(from, to, new BigDecimal("1.00")));
        assertThatThrownBy(() -> transfer.requireSameIntent(transfer.reversed(BigDecimal.ONE)))
                .isInstanceOf(Movement.IdempotencyConflict.class).hasMessage("Idempotency key reused");
        assertThatThrownBy(() -> transfer.requireSameIntent(new Movement(from, to, BigDecimal.TEN)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void onlyCapturedFundsMayBeReversed() {
        assertThat(PaymentState.refundable("COMPLETED")).isTrue();
        assertThat(PaymentState.refundable("PARTIALLY_REFUNDED")).isTrue();
        assertThat(PaymentState.refundable("REFUNDED")).isFalse();
        assertThat(PaymentState.refundable("UNKNOWN")).isFalse();
        assertThat(PaymentState.afterRefund(BigDecimal.TEN,BigDecimal.ONE)).isEqualTo(PaymentState.PARTIALLY_REFUNDED);
        assertThat(PaymentState.afterRefund(BigDecimal.TEN,new BigDecimal("10.00"))).isEqualTo(PaymentState.REFUNDED);
        assertThatThrownBy(() -> PaymentState.afterRefund(BigDecimal.ONE,BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
