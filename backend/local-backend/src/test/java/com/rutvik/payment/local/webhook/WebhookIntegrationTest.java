package com.rutvik.payment.local.webhook;

import com.rutvik.payment.local.WalletController.*;
import com.rutvik.payment.local.WalletService;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.*;
import org.springframework.transaction.support.TransactionTemplate;
import static com.rutvik.payment.local.webhook.WebhookController.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class WebhookIntegrationTest {
    private static final AtomicInteger response=new AtomicInteger();
    private static final AtomicInteger requests=new AtomicInteger();
    private static final AtomicReference<String> correlation=new AtomicReference<>();
    private static final AtomicReference<CountDownLatch> entered=new AtomicReference<>();
    private static final AtomicReference<CountDownLatch> release = new AtomicReference<>();
    private static HttpServer receiver;
    private static String url;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry config) throws IOException {
        receiver=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        receiver.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        url="http://127.0.0.1:"+receiver.getAddress().getPort()+"/events";
        receiver.createContext("/events", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                correlation.set(exchange.getRequestHeaders().getFirst("X-Correlation-ID"));
                requests.incrementAndGet();
                var responseGate = release.get();
                int code=response.get();
                entered.get().countDown();
                if (code==0) {
                    try { responseGate.await(5, TimeUnit.SECONDS); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                    return;
                }
                if (code==429) exchange.getResponseHeaders().set("Retry-After","60");
                if (code==302) exchange.getResponseHeaders().set("Location",url);
                exchange.sendResponseHeaders(code,-1);
            }
        });
        receiver.start();
        String master=UUID.randomUUID().toString();
        config.add("WEBHOOK_MASTER_KEY", () -> master);
        config.add("WEBHOOK_DESTINATIONS", () -> url);
        config.add("WEBHOOK_TEST_LOOPBACK", () -> "true");
        config.add("webhooks.initial", () -> 3600000);
        config.add("webhooks.attempts", () -> 2);
        config.add("webhooks.timeout-ms", () -> 600);
    }

    @AfterAll static void close() {
        receiver.stop(0);
        ((ExecutorService)receiver.getExecutor()).close();
    }

    @Autowired WebhookController hooks;
    @Autowired WebhookWorker worker;
    @Autowired WebhookOutbox store;
    @Autowired WalletService wallets;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate tx;
    private final UUID owner=UUID.randomUUID();
    private final UUID other=UUID.randomUUID();
    private final Jwt jwt=token(owner);
    private UUID source, target, sub;

    private Jwt token(UUID user) {
        return Jwt.withTokenValue("fixture").header("alg","none").subject(user.toString()).claim("role","CUSTOMER").build();
    }

    @BeforeEach void setup() {
        response.set(204);
        requests.set(0);
        correlation.set(null);
        entered.set(new CountDownLatch(1));
        release.set(new CountDownLatch(1));
        for (var user : List.of(owner,other)) {
            db.update("INSERT INTO auth_schema.accounts(id,email,password_hash,role) VALUES(?,?,?,'CUSTOMER')",
                    user,user+"@example.test","fixture");
        }
        source=(UUID)wallets.create(owner,jwt).get("id");
        target=(UUID)wallets.create(other,token(other)).get("id");
        wallets.deposit(source,BigDecimal.TEN,owner.toString(),jwt);
        sub=hooks.register(jwt,new Endpoint(url)).subscription().id();
    }

    @AfterEach void remove() { release.get().countDown(); hooks.delete(jwt,sub); }

    private UUID payment() {
        return (UUID)wallets.payment(new PaymentRequest(source,target,BigDecimal.ONE),owner.toString(),jwt).get("id");
    }

    private Delivery delivery() {
        return hooks.deliveries(jwt,sub,false,0,10).getFirst();
    }

    private List<Attempt> attempts() { return hooks.attempts(jwt,sub,delivery().id(),0,10); }

    private void advance() {
        db.update("UPDATE transaction_schema.webhook_deliveries SET due_at=now() WHERE subscription_id=?",sub);
    }

    @Test void rolledBackCommandsEmitNothingAndReplaysProduceOneOccurrence() {
        tx.executeWithoutResult(status -> {
            payment();
            assertThatThrownBy(worker::one).isInstanceOf(IllegalStateException.class);
            status.setRollbackOnly();
        });
        assertThat(db.queryForObject("SELECT count(*) FROM transaction_schema.webhook_events WHERE owner_id=?",
                Integer.class,owner)).isZero();
        UUID id=payment();
        assertThat(payment()).isEqualTo(id);
        assertThat(hooks.deliveries(jwt,sub,false,0,20)).hasSize(1);
        wallets.cancel(id,jwt);
        assertThat(hooks.deliveries(jwt,sub,false,0,20)).extracting(Delivery::type)
                .containsExactly("payment.cancelled","payment.created");
        assertThat(requests.get()).isZero();
    }

    @Test void concurrentClaimsSendOnce() throws Exception {
        UUID paymentId=payment();
        try (var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks=pool.invokeAll(Collections.nCopies(6,(Callable<Boolean>)worker::one), 10, TimeUnit.SECONDS);
            int successes=0;
            for (var task:tasks) if (task.get()) successes++;
            assertThat(successes).isOne();
        }
        assertThat(correlation.get()).isEqualTo(paymentId.toString());
        assertThat(requests.get()).isOne();
        assertThat(delivery().status()).isEqualTo("DELIVERED");
        assertThat(attempts().getFirst().httpStatus()).isEqualTo(204);
    }

    @Test void eachCommittedPartialRefundHasItsOwnPairOfEvents() {
        var id=(UUID)wallets.payment(new PaymentRequest(source,target,BigDecimal.TEN),"order-"+owner,jwt).get("id");
        wallets.settle(id);
        tx.executeWithoutResult(status -> {
            wallets.refund(id,jwt,BigDecimal.ONE,"rolled-back");
            assertThat(hooks.deliveries(jwt,sub,false,0,10)).hasSize(4);
            status.setRollbackOnly();
        });
        assertThat(hooks.deliveries(jwt,sub,false,0,10)).hasSize(2);
        for (var key : List.of("part-one","part-one","part-two")) {
            wallets.refund(id,jwt,BigDecimal.ONE,key);
        }
        var rows=hooks.deliveries(jwt,sub,false,0,10);
        assertThat(rows).extracting(Delivery::eventId).doesNotHaveDuplicates();
        assertThat(rows).extracting(Delivery::type).containsExactlyInAnyOrder("payment.created","payment.completed",
                "refund.completed","refund.completed","payment.partially_refunded","payment.partially_refunded");
    }

    @Test void backgroundPoolDrainsAndExposesResults() throws Exception {
        payment();
        worker.poll();
        assertThat(entered.get().await(5,TimeUnit.SECONDS)).isTrue();
        org.awaitility.Awaitility.await().atMost(5, TimeUnit.SECONDS)
                .until(() -> "DELIVERED".equals(delivery().status()));
        assertThat(delivery().status()).isEqualTo("DELIVERED");
        assertThat(store.events()).isPositive();
        assertThat(store.count("DELIVERED")).isPositive();
    }

    @Test void staleLeaseCannotAcknowledgeNewClaim() {
        payment();
        var stale=store.claim(2,10);
        assertThat(store.claim(2,10)).isNull();
        expire();
        var fresh=store.claim(2,10);
        assertThat(store.finish(stale,"DELIVERED","HTTP",200,0)).isFalse();
        assertThat(attempts()).extracting(Attempt::outcome).containsExactly("PROCESSING","LEASE_EXPIRED");
        expire();
        assertThat(store.claim(2,10)).isNull();
        assertThat(delivery().status()).isEqualTo("DEAD_LETTER");
        assertThat(store.finish(fresh,"DELIVERED","HTTP",200,0)).isFalse();
    }

    private void expire() {
        db.update("UPDATE transaction_schema.webhook_deliveries SET lease_until=now()-interval '1 minute' WHERE subscription_id=?",sub);
    }

    @Test void retryAfterExhaustionAndRecoveryPreserveHistory() {
        payment();
        response.set(429);
        worker.one();
        assertThat(delivery().status()).isEqualTo("RETRY");
        assertThat(delivery().dueAt()).isAfter(java.time.Instant.now().plusSeconds(45));
        assertThat(worker.one()).isFalse();
        advance();
        response.set(503);
        worker.one();
        var failed=hooks.deliveries(jwt,sub,true,0,10).getFirst();
        assertThat(failed.status()).isEqualTo("DEAD_LETTER");
        hooks.retry(jwt,sub,failed.id());
        assertThatThrownBy(() -> hooks.retry(jwt,sub,failed.id())).isInstanceOf(IllegalStateException.class);
        response.set(200);
        worker.one();
        assertThat(delivery().eventId()).isEqualTo(failed.eventId());
        assertThat(attempts()).extracting(Attempt::httpStatus).containsExactly(200,503,429);
    }

    @Test void permanentFailureCannotReverseCapturedPaymentOrRefund() {
        UUID id=payment();
        wallets.settle(id);
        response.set(302);
        while (worker.one()) assertThat(requests.get()).isLessThanOrEqualTo(2);
        assertThat(requests.get()).isEqualTo(2);
        assertThat(wallets.paymentGet(id,jwt).get("status")).isEqualTo("COMPLETED");
        wallets.refund(id,jwt,null,null);
        response.set(400);
        while (worker.one()) assertThat(requests.get()).isLessThanOrEqualTo(4);
        assertThat(hooks.deliveries(jwt,sub,true,0,10)).hasSize(4);
        assertThat(wallets.paymentGet(id,jwt).get("status")).isEqualTo("REFUNDED");
        assertThat(wallets.reconcile(source,jwt).get("reconciled")).isEqualTo(true);
    }

    @Test void disabledSubscriptionsPauseOutstandingWorkAndSkipNewEvents() {
        UUID id=payment();
        hooks.state(jwt,sub,new State(false));
        wallets.cancel(id,jwt);
        assertThat(worker.one()).isFalse();
        assertThat(hooks.deliveries(jwt,sub,false,0,10)).hasSize(1);
        hooks.state(jwt,sub,new State(true));
        assertThat(worker.one()).isTrue();
        assertThat(requests.get()).isOne();
    }

    @Test void receiverTimeoutAnd408AreTransient() {
        payment();
        response.set(408);
        worker.one();
        assertThat(delivery().status()).isEqualTo("RETRY");
        advance();
        response.set(0);
        worker.one();
        assertThat(attempts().getFirst().outcome()).isEqualTo("TIMEOUT");
    }

    @Test void interruptedSenderCanRecover() throws Exception {
        payment();
        response.set(0);
        var task=new FutureTask<Boolean>(worker::one);
        Thread thread=Thread.startVirtualThread(task);
        assertThat(entered.get().await(5,TimeUnit.SECONDS)).isTrue();
        thread.interrupt();
        assertThat(task.get(5,TimeUnit.SECONDS)).isTrue();
        assertThat(attempts().getFirst().outcome()).isEqualTo("INTERRUPTED");
        advance();
        response.set(200);
        worker.one();
        assertThat(delivery().status()).isEqualTo("DELIVERED");
    }

    @Test void anotherAccountCannotManageOrReadSubscriptions() {
        var stranger=token(other);
        assertThat(hooks.list(stranger,0,10)).isEmpty();
        assertThatThrownBy(() -> hooks.rotate(stranger,sub)).isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
        assertThatThrownBy(() -> hooks.deliveries(stranger,sub,false,0,10)).isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
        assertThatThrownBy(() -> hooks.delete(stranger,sub)).isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
        assertThatThrownBy(() -> hooks.list(jwt,-1,10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> hooks.register(jwt,new Endpoint("http://127.0.0.1:1234/other")))
                .isInstanceOf(IllegalArgumentException.class);
        var first=hooks.replace(jwt,sub,new Endpoint(url));
        assertThat(hooks.rotate(jwt,sub).secret()).isNotEqualTo(first.secret());
        assertThat(first.toString()).doesNotContain(first.secret());
    }

    @Test @Timeout(20) void rotationAndPauseDoNotLoseOutstandingDelivery() throws Exception {
        payment();
        var original = hooks.rotate(jwt, sub).secret();
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var rotation = pool.submit(() -> {
                gate.await(5, TimeUnit.SECONDS);
                return hooks.rotate(jwt, sub);
            });
            var pause = pool.submit(() -> {
                gate.await(5, TimeUnit.SECONDS);
                return hooks.state(jwt, sub, new State(false));
            });
            assertThat(rotation.get(10, TimeUnit.SECONDS).secret()).isNotEqualTo(original);
            assertThat(pause.get(10, TimeUnit.SECONDS).enabled()).isFalse();
        }
        assertThat(hooks.list(jwt, 0, 10).getFirst().enabled()).isFalse();
        assertThat(worker.one()).isFalse();
        hooks.state(jwt, sub, new State(true));
        assertThat(worker.one()).isTrue();
        assertThat(requests.get()).isOne();
        assertThat(delivery().status()).isEqualTo("DELIVERED");
    }

    @Test void cancellationCanArriveBeforeRetriedCreationWithoutReopeningPayment() {
        var id = payment();
        var created = delivery();
        response.set(429);
        assertThat(worker.one()).isTrue();
        wallets.cancel(id, jwt);
        response.set(204);
        assertThat(worker.one()).isTrue();
        var cancelled = delivery();
        assertThat(cancelled.type()).isEqualTo("payment.cancelled");
        assertThat(cancelled.status()).isEqualTo("DELIVERED");
        advance();
        assertThat(worker.one()).isTrue();
        assertThat(hooks.attempts(jwt, sub, created.id(), 0, 10)).extracting(Attempt::httpStatus)
                .containsExactly(204, 429);
        assertThat(wallets.paymentGet(id, jwt).get("status")).isEqualTo("CANCELLED");
        assertThat(hooks.deliveries(jwt, sub, false, 0, 10)).extracting(Delivery::status)
                .containsExactly("DELIVERED", "DELIVERED");
    }
}
