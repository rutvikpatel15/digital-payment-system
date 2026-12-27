package com.rutvik.payment.local.webhook;

import org.junit.jupiter.api.Test;
import static com.rutvik.payment.local.webhook.WebhookRetryPolicy.*;
import static org.assertj.core.api.Assertions.assertThat;

class RetryDecisionTest {
    @Test void onlyTransientFailuresCanConsumeAnotherAttempt() {
        for (int code : new int[]{408,429,500,599}) {
            var result = new Result(code,Outcome.HTTP,null);
            assertThat(result.decide(1,2)).isEqualTo(Decision.RETRY);
            assertThat(result.decide(2,2)).isEqualTo(Decision.DEAD_LETTER);
        }
        assertThat(new Result(204,Outcome.HTTP,null).decide(2,2)).isEqualTo(Decision.DELIVERED);
        assertThat(new Result(302,Outcome.HTTP,null).decide(1,2)).isEqualTo(Decision.DEAD_LETTER);
        assertThat(new Result(null,Outcome.BLOCKED,null).decide(1,2)).isEqualTo(Decision.DEAD_LETTER);
    }
}
