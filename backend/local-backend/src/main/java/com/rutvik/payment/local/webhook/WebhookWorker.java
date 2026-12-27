package com.rutvik.payment.local.webhook;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import com.rutvik.payment.local.webhook.WebhookRetryPolicy.Decision;
import com.rutvik.payment.local.webhook.WebhookRetryPolicy.Outcome;
import com.rutvik.payment.local.webhook.WebhookRetryPolicy.Result;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
final class WebhookWorker {
    private static final Logger log=LoggerFactory.getLogger(WebhookWorker.class);
    private final WebhookOutbox store;
    private final WebhookSecurity security;
    private final MeterRegistry meters;
    private final int batch, maximum, workers, lease;
    private final Duration timeout;
    private final WebhookSender sender;
    private final ExecutorService pool=Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicInteger active=new AtomicInteger();

    WebhookWorker(WebhookOutbox store, WebhookSecurity security, MeterRegistry meters,
                  @Value("${webhooks.batch:8}") int batch, @Value("${webhooks.attempts:6}") int attempts,
                  @Value("${webhooks.workers:2}") int workers, @Value("${webhooks.connect-ms:2000}") int connect,
                  @Value("${webhooks.timeout-ms:5000}") int timeout) {
        this.store=store;
        this.security=security;
        this.meters=meters;
        this.batch=Math.clamp(batch,1,100);
        maximum=Math.clamp(attempts,1,12);
        this.workers=Math.clamp(workers,1,8);
        this.timeout=Duration.ofMillis(Math.clamp(timeout,100,30000));
        lease=15+(int)this.timeout.toSeconds();
        sender = new WebhookSender(security,connect,this.timeout);
        meters.gauge("webhook.workers.active",active);
        meters.gauge("webhook.events.created",store,WebhookOutbox::events);
        for (String state : new String[]{"PENDING","PROCESSING","RETRY","DEAD_LETTER"}) {
            meters.gauge("webhook.queue",io.micrometer.core.instrument.Tags.of("status",state),store,s -> s.count(state));
        }
    }

    @Scheduled(initialDelayString="${webhooks.initial:3000}",fixedDelayString="${webhooks.poll:1000}")
    // Serialize submissions with shutdown. Worker I/O never takes this monitor.
    synchronized void poll() {
        if (!security.configured() || pool.isShutdown()) return;
        int free=workers-active.get();
        for (int i=0;i<free;i++) {
            active.incrementAndGet();
            pool.execute(() -> {
                try {
                    for (int n=0;n<batch && !pool.isShutdown() && !Thread.currentThread().isInterrupted();n++) {
                        if (!one()) break;
                    }
                } catch (RuntimeException failure) {
                    log.atWarn().addKeyValue("error",failure.getClass().getSimpleName()).log("Webhook worker stopped batch");
                } finally { active.decrementAndGet(); }
            });
        }
    }

    boolean one() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Webhook worker requires a separate thread");
        }
        var job=store.claim(maximum,lease);
        if (job==null) return false;
        long start=System.nanoTime();
        Result result=sender.send(job);
        try {
            record(job,result,start);
        } finally {
            // Interrupting a virtual thread in JDBC can close its socket. Restore after commit.
            if (result.outcome()==Outcome.INTERRUPTED) Thread.currentThread().interrupt();
        }
        return true;
    }

    private void record(WebhookOutbox.Job job, Result result, long start) {
        Decision status = result.decide(job.cycle(),maximum);
        boolean retry = status == Decision.RETRY;
        long delay = retry ? WebhookRetryPolicy.backoff(job.cycle(),result.retryAfter()) : 0;
        if (store.finish(job,status.name(),result.outcome().name(),result.code(),delay)) {
            meters.counter("webhook.attempts","result",result.success() ? "success" : "failure").increment();
            if (retry) meters.counter("webhook.retries").increment();
            meters.timer("webhook.delivery.latency").record(System.nanoTime()-start,TimeUnit.NANOSECONDS);
            log.atInfo().addKeyValue("eventId",job.eventId()).addKeyValue("correlationId",job.correlationId())
                    .addKeyValue("delivery",job.id()).addKeyValue("attempt",job.attempt())
                    .addKeyValue("status",status).addKeyValue("outcome",result.outcome())
                    .addKeyValue("httpStatus",result.code()).log("Webhook delivery");
        }
    }

    @PreDestroy
    synchronized void stop() {
        pool.shutdown();
        try {
            if (!pool.awaitTermination(timeout.toSeconds()+5,TimeUnit.SECONDS)) pool.shutdownNow();
        } catch (InterruptedException interrupted) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        } finally { sender.close(); }
    }
}
