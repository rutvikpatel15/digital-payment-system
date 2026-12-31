package com.rutvik.payment.local;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import static com.rutvik.payment.local.WalletController.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class PostingIntegrationTest {
    @Autowired WalletService service;
    @Autowired OperationsService operations;
    @Autowired JdbcTemplate db;
    @Autowired LocalEvents events;
    @Autowired TransactionTemplate tx;
    @MockitoSpyBean PaymentRepository repository;

    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final Jwt sender = token(owner);
    private UUID source, destination;

    private Jwt token(UUID id) {
        return Jwt.withTokenValue("synthetic").header("alg","none").subject(id.toString())
                .claim("role","CUSTOMER").build();
    }

    @BeforeEach void fund() {
        for (UUID id : List.of(owner, other)) {
            db.update("INSERT INTO auth_schema.accounts(id,email,password_hash,role) VALUES(?,?,?,'CUSTOMER')",
                    id, id + "@test.local", "fixture");
        }
        source = (UUID)service.create(owner, sender).get("id");
        destination = (UUID)service.create(other, token(other)).get("id");
        var first = service.deposit(source, BigDecimal.TEN, owner.toString(), sender);
        assertThat(service.deposit(source, BigDecimal.TEN, owner.toString(), sender)).isEqualTo(first);
    }

    @Test void competingBrowserIntentsAndLostResponsesCannotDoubleCharge() throws Exception {
        var request = new PaymentRequest(source, destination, BigDecimal.valueOf(4));
        var accepted = race(Collections.<Callable<Boolean>>nCopies(4, () -> {
            try {
                service.prepare(request, UUID.randomUUID(), null, sender);
                return true;
            } catch (org.springframework.web.server.ResponseStatusException conflict) {
                assertThat(conflict.getStatusCode().value()).isEqualTo(409);
                return false;
            }
        }));
        assertThat(accepted).containsOnlyOnce(true);
        var prepared = service.checkout(source, sender).getFirst();
        assertThat(prepared).containsEntry("status","PREPARED");
        UUID key = (UUID)prepared.get("intent_id");
        balances(10);
        var replies = race(Collections.<Callable<Map<String,Object>>>nCopies(4,
                () -> service.payment(request,key.toString(),sender)));
        UUID id = (UUID)replies.getFirst().get("id");
        assertThat(replies).allSatisfy(r -> assertThat(r.get("id")).isEqualTo(id));
        assertThat(service.prepare(request,key,null,sender)).containsEntry("payment_id",id);
        assertThatThrownBy(() -> service.prepare(request,UUID.randomUUID(),key,sender))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        service.settle(id);
        assertThat(service.checkout(source,sender).getFirst()).containsEntry("status","COMPLETED");
        assertThat(service.payment(request,key.toString(),sender)).containsEntry("id",id);
        assertThat(service.history(source,0,10,sender)).hasSize(1);
        balances(6);
        assertThatThrownBy(() -> service.prepare(request,UUID.randomUUID(),null,sender))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(service.prepare(request,UUID.randomUUID(),key,sender)).containsEntry("status","PREPARED");
    }

    @Test void refundTotalsSpanPagesAndDeletingContactsLeavesBooksIntact() {
        service.save(destination,"Recipient",sender);
        UUID id=capture();
        service.refund(id,sender,new BigDecimal("2.15"),"first");
        service.refund(id,sender,new BigDecimal("3.45"),"second");
        service.refund(id,sender,new BigDecimal("2.15"),"first");
        var page=service.refundHistory(id,0,1,sender);
        assertThat(page.originalAmount()).isEqualByComparingTo("10");
        assertThat(page.totalRefunded()).isEqualByComparingTo("5.60");
        assertThat(page.remainingRefundable()).isEqualByComparingTo("4.40");
        assertThat(page.hasMore()).isTrue();
        var next=service.refundHistory(id,1,1,sender);
        assertThat(next.hasMore()).isFalse();
        assertThat(next.refunds().getFirst()).containsKeys("created_at","status","transfer_id");
        assertThat(next.refunds().getFirst().get("id")).isNotEqualTo(page.refunds().getFirst().get("id"));
        service.refund(id,sender,null,null);
        service.deleteBeneficiary(destination,sender);
        assertThat(service.saved(sender)).isEmpty();
        var full=service.refundHistory(id,0,20,sender);
        assertThat(full.refunds()).hasSize(3);
        assertThat(full.remainingRefundable()).isEqualByComparingTo("0");
        assertThat(service.history(source,0,10,sender)).hasSize(4);
        balances(10);
    }

    private UUID submit(int amount) {
        return (UUID)service.payment(new PaymentRequest(source, destination, BigDecimal.valueOf(amount)),
                "payment-test-" + owner, sender).get("id");
    }

    private UUID capture() {
        UUID id = submit(10);
        assertThat(service.settle(id)).isEqualTo("payment.completed");
        return id;
    }

    @Test void freshPartialAfterFullReversalCannotPostAnotherTransfer() {
        UUID id = capture();
        var first = service.refund(id, sender, BigDecimal.ONE, "first");
        service.refund(id, sender, null, null);
        var history = service.history(source, 0, 10, sender);
        assertThat(history).hasSize(3);
        assertThat(service.refund(id, sender, BigDecimal.ONE, "first")).isEqualTo(first);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.refund(id, sender, BigDecimal.ONE, "new"))
                .isInstanceOf(IllegalStateException.class).hasMessage("Payment not refundable");
        assertThat(repository.refunded(id)).isEqualByComparingTo("10");
        assertThat(service.history(source, 0, 10, sender)).isEqualTo(history);
        balances(10);
    }

    @Test void replayAfterFullReversalKeepsOriginalRefundAndPaymentIdentity() {
        UUID id = capture();
        var original = service.refund(id, sender, new BigDecimal("2.00"), "first");
        var rest = service.refund(id, sender, null, null);
        assertThat(service.refund(id, sender, new BigDecimal("2.0"), "first")).isEqualTo(original);
        assertThat(service.refund(id, sender, null, null)).isEqualTo(rest);
        assertThat(submit(10)).isEqualTo(id);
        assertThat(service.settle(id)).isEqualTo("payment.REFUNDED");
        assertThat(service.history(source, 0, 10, sender)).hasSize(3);
        balances(10);
    }

    @Test void staleSettlementWritesCannotOverwriteACapture() {
        UUID id = capture();
        var captured = service.paymentGet(id, sender);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> repository.decline(id)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> repository.complete(id, UUID.randomUUID())))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(service.paymentGet(id, sender)).isEqualTo(captured);
        balances(0);
    }

    private void balances(int expected) {
        var debit = service.reconcile(source, sender);
        var credit = service.reconcile(destination, token(other));
        assertThat(debit.get("reconciled")).isEqualTo(true);
        assertThat(credit.get("reconciled")).isEqualTo(true);
        assertThat((BigDecimal)debit.get("balance")).isEqualByComparingTo(BigDecimal.valueOf(expected));
        assertThat((BigDecimal)credit.get("balance")).isEqualByComparingTo(BigDecimal.valueOf(10 - expected));
        assertThat(db.queryForList("""
                SELECT operation_id FROM transaction_schema.ledger_entries
                WHERE operation_id IN (SELECT operation_id FROM transaction_schema.ledger_entries WHERE account_id=?)
                GROUP BY operation_id HAVING count(*)<>2 OR sum(amount)<>0 OR count(distinct account_id)<>2
                """, source.toString())).isEmpty();
    }

    private <T> List<T> race(List<Callable<T>> actions) throws Exception {
        var barrier = new CyclicBarrier(actions.size());
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = new ArrayList<Future<T>>();
            for (var action : actions) results.add(workers.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return action.call();
            }));
            var values = new ArrayList<T>();
            for (var result : results) values.add(result.get(30, TimeUnit.SECONDS));
            return values;
        }
    }

    @Test void equalTimestampsHaveStablePagesAndSignedHistory() {
        tx.executeWithoutResult(status -> {
            // PostgreSQL now() is fixed at transaction start for both inserts.
            for (int i=0;i<2;i++) {
                service.transfer(new TransferRequest(source, destination, BigDecimal.ONE), owner+"-"+i, sender);
                service.payment(new PaymentRequest(source, destination, BigDecimal.ONE), owner+"-"+i, sender);
            }
        });
        for (int page=0;page<2;page++) {
            assertThat(service.payments(source,page,1,sender)).containsExactly(service.payments(source,0,2,sender).get(page));
            assertThat(service.history(source,page,1,sender)).containsExactly(service.history(source,0,2,sender).get(page));
        }
        var day = java.time.LocalDate.now();
        var entries = service.transactions(source,"",day.minusDays(1),day.plusDays(1),0,sender);
        assertThat(entries).hasSize(3);
        assertThat(entries.stream().map(e -> (BigDecimal)e.get("amount")).reduce(BigDecimal.ZERO,BigDecimal::add))
                .isEqualByComparingTo("8");
        balances(8);
    }

    @Test void sameKeyAndRepeatedSettlementPostExactlyOnce() throws Exception {
        assertThat(db.queryForObject("SHOW transaction_isolation", String.class)).isEqualTo("read committed");
        var ids = race(Collections.<Callable<UUID>>nCopies(8, () -> submit(7)));
        assertThat(ids).containsOnly(ids.getFirst());
        race(Collections.<Callable<String>>nCopies(6, () -> service.settle(ids.getFirst())));
        assertThat(service.history(source, 0, 100, sender)).hasSize(1);
        assertThat(service.payments(source, 0, 100, sender)).hasSize(1);
        assertThat(service.history(source, Integer.MAX_VALUE, 100, sender)).isEmpty();
        assertThat(service.payments(source, Integer.MAX_VALUE, 100, sender)).isEmpty();
        balances(3);
    }

    private boolean trySubmit(int value) {
        try { submit(value); return true; }
        catch (IllegalArgumentException conflict) {
            assertThat(conflict).hasMessage("Idempotency key reused");
            return false;
        }
    }

    @Test void conflictingPaymentIntentsHaveOneWinner() throws Exception {
        assertThat(this.<Boolean>race(List.of(() -> trySubmit(4), () -> trySubmit(5))))
                .containsExactlyInAnyOrder(true, false);
        var rows = service.payments(source, 0, 10, sender);
        assertThat(rows).hasSize(1);
        service.settle((UUID)rows.getFirst().get("id"));
        balances(10 - ((BigDecimal)rows.getFirst().get("amount")).intValueExact());
    }

    @Test void insufficientBalanceIsTerminal() {
        UUID id = submit(11);
        assertThat(service.settle(id)).isEqualTo("payment.failed");
        service.settle(id);
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("FAILED");
        assertThat(service.history(source, 0, 10, sender)).isEmpty();
        balances(10);
    }

    @Test void cancellationAndSettlementSerialize() throws Exception {
        UUID id = submit(10);
        var results = this.<String>race(List.of(() -> service.settle(id), () -> {
            try { return service.cancel(id, sender).get("status").toString(); }
            catch (IllegalStateException settled) {
                assertThat(settled).hasMessage("Only pending payments can be cancelled");
                return "COMPLETED";
            }
        }));
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo(results.getLast());
        balances(results.getLast().equals("CANCELLED") ? 10 : 0);
    }

    private boolean partial(UUID id, int value, String key) {
        try { service.refund(id, sender, BigDecimal.valueOf(value), key); return true; }
        catch (IllegalArgumentException | IllegalStateException declined) {
            assertThat(declined.getMessage()).isIn("Refund exceeds remaining payment", "Payment not refundable");
            return false;
        }
    }

    @Test void competingPartialRefundsCannotOverdrawCapture() throws Exception {
        UUID id = capture();
        assertThat(this.<Boolean>race(List.of(() -> partial(id, 6, "a"), () -> partial(id, 6, "b"))))
                .containsExactlyInAnyOrder(true, false);
        balances(6);
        assertThat(repository.refunded(id)).isEqualByComparingTo("6");
        service.refund(id, sender, BigDecimal.valueOf(4), "rest");
        balances(10);
    }

    @Test void duplicatePartialRefundReturnsSameReversal() throws Exception {
        UUID id = capture();
        var rows = race(Collections.<Callable<Map<String,Object>>>nCopies(4,
                () -> service.refund(id, sender, BigDecimal.ONE, "same")));
        assertThat(rows).containsOnly(rows.getFirst());
        assertThatThrownBy(() -> service.refund(id, sender, BigDecimal.TEN, "same"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Key reused with changed amount");
        balances(1);
    }

    @Test void fullAndPartialRefundSerialize() throws Exception {
        UUID id = capture();
        this.<Boolean>race(List.of(() -> partial(id, 3, "part"), () -> {
            service.refund(id, sender, null, null);
            return true;
        }));
        service.refund(id, sender, null, null);
        assertThat(repository.refunded(id)).isEqualByComparingTo("10");
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("REFUNDED");
        balances(10);
    }

    private void failAfterJournal() {
        doAnswer(call -> {
            call.callRealMethod();
            throw new IllegalStateException("post-write failure");
        }).when(repository).post(any(), anyString(), any(), any(), any());
    }

    @Test void unexpectedSettlementFailureRollsBackJournalAndBalances() {
        UUID id = submit(10);
        failAfterJournal();
        assertThatThrownBy(() -> service.settle(id)).hasMessage("post-write failure");
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("PENDING");
        assertThat(service.history(source, 0, 10, sender)).isEmpty();
        assertThat(service.entries(source, sender)).hasSize(1);
        balances(10);
        reset(repository);
        service.settle(id);
        balances(0);
    }

    @Test void failedReversalRollsBackAndAllowsRetry() {
        UUID id = capture();
        failAfterJournal();
        assertThatThrownBy(() -> service.refund(id, sender, null, null)).hasMessage("post-write failure");
        assertThat(repository.refunded(id)).isEqualByComparingTo("0");
        assertThat(service.history(source, 0, 10, sender)).hasSize(1);
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("COMPLETED");
        balances(0);
        reset(repository);
        service.refund(id, sender, null, null);
        balances(10);
    }

    @Test void reconciliationSeesOnlyCompletePostingsAndDetectsProjectionDrift() throws Exception {
        var posted = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var writer = pool.submit(() -> tx.executeWithoutResult(status -> {
                service.transfer(new TransferRequest(source, destination, BigDecimal.ONE), owner.toString(), sender);
                posted.countDown();
                try { assertThat(release.await(10, TimeUnit.SECONDS)).isTrue(); }
                catch (InterruptedException e) { throw new AssertionError(e); }
            }));
            try {
                assertThat(posted.await(10, TimeUnit.SECONDS)).isTrue();
                balances(10);
            } finally { release.countDown(); }
            writer.get(10, TimeUnit.SECONDS);
        }
        balances(9);
        tx.executeWithoutResult(status -> {
            long before = (Long)operations.reconciliation().get("mismatches");
            db.update("UPDATE wallet_schema.wallet_balances SET available=0 WHERE wallet_id=?", source);
            assertThat(service.reconcile(source, sender).get("reconciled")).isEqualTo(false);
            assertThat(operations.reconciliation().get("mismatches")).isEqualTo(before + 1);
            service.reconcileAll();
            assertThat(db.queryForObject("""
                    SELECT count(*) FROM transaction_schema.reconciliation_runs WHERE wallet_id=? AND NOT reconciled
                    """, Integer.class, source)).isPositive();
            status.setRollbackOnly();
        });
        balances(9);
    }

    @Test void interruptedWorkerRollsBackAndRedeliveryCannotDoubleDebit() throws Exception {
        UUID id = submit(10);
        // Older synthetic jobs can otherwise fill the worker's entire bounded batch.
        assertThat(db.update("""
                UPDATE transaction_schema.outbox_events SET available_at=now()-interval '7 days'
                WHERE event_key=? AND topic='payment.request' AND status='PENDING'
                """,id.toString())).isOne();
        var worker = new CompletableFuture<Thread>();
        doAnswer(call -> {
            call.callRealMethod();
            worker.complete(Thread.currentThread());
            try { new CountDownLatch(1).await(15, TimeUnit.SECONDS); }
            catch (InterruptedException interrupted) {
                throw new IllegalStateException("Interrupted during posting", interrupted);
            }
            throw new AssertionError("Worker was not interrupted");
        }).when(repository).post(any(), eq("payment-" + id), any(), any(), any());
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var delivery = pool.submit(events::deliver);
            worker.get(10, TimeUnit.SECONDS).interrupt();
            delivery.get(20, TimeUnit.SECONDS);
        }
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("PENDING");
        balances(10);
        reset(repository);
        assertThat(db.update("""
                UPDATE transaction_schema.outbox_events SET available_at=now()-interval '1 day'
                WHERE event_key=? AND status='RETRY' AND retry_count=1
                """, id.toString())).isOne();
        events.deliver();
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("COMPLETED");
        assertThat(db.update("""
                UPDATE transaction_schema.outbox_events SET status='PROCESSING',lease_expires_at=now()-interval '1 day'
                WHERE event_key=? AND status='SUCCESS'
                """, id.toString())).isOne();
        events.deliver();
        assertThat(service.history(source, 0, 10, sender)).hasSize(1);
        assertThat(db.queryForObject("SELECT count(*) FROM notification_schema.notifications WHERE event_key=?",
                Integer.class, id.toString())).isOne();
        balances(0);
    }

    @Test void deadLetterRecoveryDoesNotReopenFailedPayment() {
        UUID id = submit(10);
        db.update("""
                UPDATE transaction_schema.outbox_events SET retry_count=5,payload='{}'::jsonb,
                available_at=now()-interval '1 day' WHERE event_key=?
                """, id.toString());
        events.deliver();
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("FAILED");
        assertThat(db.update("""
                UPDATE transaction_schema.outbox_events SET status='RETRY',available_at=now()-interval '1 day',
                payload=jsonb_build_object('ownerId',?::text) WHERE event_key=? AND status='DEAD_LETTER' AND retry_count=6
                """, owner.toString(), id.toString())).isOne();
        events.deliver();
        assertThat(service.paymentGet(id, sender).get("status")).isEqualTo("FAILED");
        assertThat(db.queryForObject("SELECT status FROM transaction_schema.outbox_events WHERE event_key=?",
                String.class, id.toString())).isEqualTo("SUCCESS");
        assertThat(service.history(source, 0, 10, sender)).isEmpty();
        balances(10);
    }

    @Test @Timeout(45) void opposingTransfersLockInConsistentOrderAndConserveFunds() throws Exception {
        service.transfer(new TransferRequest(source, destination, BigDecimal.valueOf(5)), owner+"-fund", sender);
        race(List.of(
                () -> service.transfer(new TransferRequest(source, destination, BigDecimal.ONE), owner+"-out", sender),
                () -> service.transfer(new TransferRequest(destination, source, BigDecimal.valueOf(2)),
                        other+"-back", token(other))));
        balances(6);
        assertThat(service.history(source, 0, 10, sender)).hasSize(3);
    }

    @Test void beneficiaryRenameIsOwnerScopedAndCannotTargetSelf() {
        assertThatThrownBy(() -> service.save(source, "Self", sender)).isInstanceOf(IllegalArgumentException.class);
        for (String name : List.of(" ", "x".repeat(81))) {
            assertThatThrownBy(() -> service.save(destination, name, sender)).isInstanceOf(IllegalArgumentException.class);
        }
        service.save(destination, "Old", sender);
        service.save(destination, "New", sender);
        assertThat(service.saved(sender)).containsExactly(Map.of("wallet_id", destination, "nickname", "New"));
        assertThat(service.saved(token(other))).isEmpty();
        balances(10);
    }

    @Test @Timeout(20) void walletPostingCanProceedDuringForeignKeyValidation() throws Exception {
        // Hold the same lock as a concurrent payment insert until the other transaction completes.
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            tx.executeWithoutResult(status -> {
                db.queryForObject("SELECT id FROM wallet_schema.wallets WHERE id=? FOR KEY SHARE",
                        UUID.class, destination);
                var transfer = executor.submit(() -> service.transfer(
                        new TransferRequest(source, destination, BigDecimal.ONE), owner+"-fk", sender));
                assertThatCode(() -> transfer.get(8, TimeUnit.SECONDS)).doesNotThrowAnyException();
            });
        }
        balances(9);
    }
}
