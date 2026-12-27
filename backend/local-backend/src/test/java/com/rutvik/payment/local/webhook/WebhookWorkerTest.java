package com.rutvik.payment.local.webhook;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WebhookWorkerTest {
    private final WebhookOutbox store=mock(WebhookOutbox.class);
    private final SimpleMeterRegistry metrics=new SimpleMeterRegistry();

    private WebhookWorker worker(String allowed) {
        var env=new MockEnvironment();
        env.setActiveProfiles("test");
        var security=new WebhookSecurity(UUID.randomUUID().toString(),allowed,true,env);
        return new WebhookWorker(store,security,metrics,1,3,1,200,500);
    }

    private WebhookOutbox.Job job(String destination) {
        var job=new WebhookOutbox.Job(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),
                UUID.randomUUID(),destination,"private-body",1,1,UUID.randomUUID(),UUID.randomUUID());
        when(store.claim(anyInt(),anyInt())).thenReturn(job);
        assertThat(job.toString()).doesNotContain(destination,"private-body");
        return job;
    }

    @Test void revalidatesStoredDestinationBeforeSending() {
        var job=job("http://127.0.0.1:12000/old");
        var worker=worker("http://127.0.0.1:12000/new");
        try {
            assertThat(worker.one()).isTrue();
            verify(store).finish(job,"DEAD_LETTER","BLOCKED",null,0);
        } finally { worker.stop(); }
    }

    @Test void networkFailureSchedulesRetry() throws Exception {
        String url;
        try (var socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))) {
            url="http://127.0.0.1:"+socket.getLocalPort()+"/unavailable";
        }
        var job=job(url);
        var worker=worker(url);
        try {
            worker.one();
            verify(store).finish(eq(job),eq("RETRY"),eq("NETWORK"),isNull(),longThat(delay -> delay>=1000));
        } finally { worker.stop(); }
    }

    @Test void failedClaimReleasesWorkerSlotAndShutdownStopsPolling() {
        var worker=worker("");
        when(store.claim(anyInt(),anyInt())).thenThrow(new IllegalStateException("fixture failure"));
        worker.poll();
        verify(store,timeout(3000)).claim(anyInt(),anyInt());
        worker.stop();
        worker.poll();
        assertThat(metrics.get("webhook.workers.active").gauge().value()).isZero();
        verify(store,times(1)).claim(anyInt(),anyInt());
    }
}
