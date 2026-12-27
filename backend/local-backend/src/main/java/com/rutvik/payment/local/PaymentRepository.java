package com.rutvik.payment.local;
 
 import com.rutvik.payment.local.domain.Movement;
 import com.rutvik.payment.local.domain.PaymentState;
 import java.math.BigDecimal;
 import java.util.Optional;
 import java.util.List;
 import java.util.Map;
 import java.util.UUID;
 import org.springframework.jdbc.core.JdbcTemplate;
 import org.springframework.stereotype.Repository;
 
 @Repository
 public class PaymentRepository {
   private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PaymentRepository.class);
   static final String RECONCILIATION = """
       SELECT w.id, w.balance=coalesce(sum(l.amount),0)
              AND b.available IS NOT DISTINCT FROM w.balance AS reconciled
       FROM wallet_schema.wallets w
       LEFT JOIN wallet_schema.wallet_balances b ON b.wallet_id=w.id
       LEFT JOIN transaction_schema.ledger_entries l ON l.account_id=w.id::text
       GROUP BY w.id,b.available
       """;

   private final JdbcTemplate db;
 
   public PaymentRepository(JdbcTemplate db) {
     this.db = db;
   }

   void lockKey(String key) {
     db.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", key);
   }

   Optional<Map<String,Object>> paymentForKey(String key) {
     return db.queryForList("SELECT * FROM payment_schema.payments WHERE idempotency_key=?", key)
         .stream().findFirst();
   }

   Optional<Map<String,Object>> transferForKey(String key) {
     return db.queryForList("SELECT * FROM transaction_schema.transfers WHERE idempotency_key=?", key)
         .stream().findFirst();
   }

   Optional<Map<String,Object>> refundForKey(UUID payment, String key) {
     return db.queryForList("SELECT * FROM payment_schema.refunds WHERE payment_id=? AND request_key=?", payment, key)
         .stream().findFirst();
   }

   Map<String,Object> transfer(UUID id) {
     return db.queryForMap("SELECT * FROM transaction_schema.transfers WHERE id=?", id);
   }

   Map<String,Object> insertPayment(UUID id, String key, Movement intent) {
     return db.queryForMap("""
         INSERT INTO payment_schema.payments(id,idempotency_key,source_wallet,destination_wallet,amount,status)
         VALUES(?,?,?,?,?,'PENDING') RETURNING *
         """, id,key,intent.source(),intent.destination(),intent.amount());
   }

   void enqueue(UUID operation, String topic, UUID wallet) {
     int inserted = db.update("""
         INSERT INTO transaction_schema.outbox_events(id,topic,event_key,payload)
         SELECT ?,?,?,jsonb_build_object('ownerId',owner_id::text,'operationId',?::text)
         FROM wallet_schema.wallets WHERE id=?
         """, UUID.randomUUID(),topic,operation.toString(),operation,wallet);
     requireOne(inserted);
     log.atDebug().addKeyValue("operationId",operation).addKeyValue("topic",topic)
         .log("Internal event inserted in current transaction");
   }

   void complete(UUID id, UUID transfer) {
     requireOne(db.update("""
         UPDATE payment_schema.payments SET status='COMPLETED',transfer_id=?,version=version+1
         WHERE id=? AND status='PENDING'
         """, transfer,id));
   }

   void decline(UUID id) {
     requireOne(db.update("""
         UPDATE payment_schema.payments SET status='FAILED',version=version+1
         WHERE id=? AND status='PENDING'
         """,id));
   }

   Map<String,Object> recordRefund(UUID id, UUID refund, UUID transfer, BigDecimal amount,
                                   String key, PaymentState next) {
     var row = db.queryForMap("""
         INSERT INTO payment_schema.refunds(id,payment_id,transfer_id,amount,status,request_key)
         VALUES(?,?,?,?,'COMPLETED',?) RETURNING *
         """, refund,id,transfer,amount,key);
     requireOne(db.update("""
         UPDATE payment_schema.payments SET status=?,version=version+1
         WHERE id=? AND status IN ('COMPLETED','PARTIALLY_REFUNDED')
         """, next.name(),id));
     return row;
   }

   private static void requireOne(int count) {
     if (count != 1) throw new org.springframework.dao.DataIntegrityViolationException("Expected one payment write");
   }
 
   public Map<String,Object> lock(UUID id) {
     return db.queryForMap("SELECT * FROM payment_schema.payments WHERE id=? FOR UPDATE", id);
   }
 
   public BigDecimal refunded(UUID id) {
     return db.queryForObject("SELECT coalesce(sum(amount),0) FROM payment_schema.refunds WHERE payment_id=?", BigDecimal.class, id);
   }
 
   public Map<String,Object> open(UUID payment, String reason) {
     return db.queryForMap("INSERT INTO payment_schema.disputes(id,payment_id,reason) VALUES(?,?,?) RETURNING *",
         UUID.randomUUID(), payment, reason);
   }
 
   public Map<String,Object> findDispute(UUID payment) {
     return db.queryForMap("SELECT * FROM payment_schema.disputes WHERE payment_id=?", payment);
   }
 
   public List<Map<String,Object>> pending(int page) {
     return db.queryForList("SELECT * FROM payment_schema.disputes WHERE status='OPEN' ORDER BY created_at,id LIMIT 50 OFFSET ?", 50L * page);
   }
 
   public Map<String,Object> lockDispute(UUID id) {
     return db.queryForMap("SELECT * FROM payment_schema.disputes WHERE id=? FOR UPDATE", id);
   }
 
   public Map<String,Object> close(UUID id, UUID admin, String status, String decision) {
     return db.queryForMap("""
         UPDATE payment_schema.disputes SET resolved_at=now(),resolved_by=?,status=?,decision=?
         WHERE id=? AND status='OPEN' RETURNING *
         """, admin, status, decision, id);
   }
 
   public record Funds(BigDecimal balance, BigDecimal dailyLimit, BigDecimal spent) {}
 
   public Funds lockFunds(UUID source, UUID destination) {
     for (UUID id : List.of(source, destination).stream().sorted().toList()) {
       // Balance changes serialize with writers but allow concurrent payment foreign-key checks.
       db.queryForObject("SELECT id FROM wallet_schema.wallets WHERE id=? FOR NO KEY UPDATE", UUID.class, id);
     }
     // Start a new statement after acquiring both locks so READ COMMITTED sees prior spend.
     return db.queryForObject("""
         SELECT w.balance, l.daily_limit,
           (SELECT coalesce(sum(amount),0) FROM transaction_schema.transfers
            WHERE source_wallet=w.id AND created_at>=date_trunc('day',now())) AS spent
         FROM wallet_schema.wallets w JOIN wallet_schema.payment_limits l ON l.owner_id=w.owner_id
         WHERE w.id=?
         """, (rs,n) -> new Funds(rs.getBigDecimal(1),rs.getBigDecimal(2),rs.getBigDecimal(3)), source);
   }
 
   public void post(UUID operation, String key, UUID source, UUID destination, BigDecimal amount) {
     db.update("""
         INSERT INTO transaction_schema.transfers(id,idempotency_key,source_wallet,destination_wallet,amount)
         VALUES(?,?,?,?,?)
         """, operation,key,source,destination,amount);
     adjust(source,amount.negate());
     adjust(destination,amount);
     journal(operation, source.toString(), destination.toString(), amount);
   }

   void creditDeposit(UUID operation, UUID wallet, BigDecimal amount) {
     adjust(wallet, amount);
     journal(operation, "SYSTEM_CLEARING", wallet.toString(), amount);
   }

   private void journal(UUID operation, String debit, String credit, BigDecimal amount) {
     int rows = db.update("""
         INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount)
         VALUES(?,?,?,?),(?,?,?,?)
         """, UUID.randomUUID(),operation,debit,amount.negate(),
              UUID.randomUUID(),operation,credit,amount);
     if (rows != 2) throw new org.springframework.dao.DataIntegrityViolationException("Incomplete journal");
   }
 
   private void adjust(UUID wallet, BigDecimal delta) {
     int current=db.update("UPDATE wallet_schema.wallets SET balance=balance+?,version=version+1 WHERE id=?",delta,wallet);
     int available=db.update("UPDATE wallet_schema.wallet_balances SET available=available+?,updated_at=now() WHERE wallet_id=?",delta,wallet);
     if (current != 1 || available != 1) throw new org.springframework.dao.DataIntegrityViolationException("Incomplete wallet");
   }
 }
