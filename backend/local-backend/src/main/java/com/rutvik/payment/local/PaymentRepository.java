package com.rutvik.payment.local;
 
 import java.math.BigDecimal;
 import java.util.List;
 import java.util.Map;
 import java.util.UUID;
 import org.springframework.jdbc.core.JdbcTemplate;
 import org.springframework.stereotype.Repository;
 
 @Repository
 public class PaymentRepository {
   private final JdbcTemplate db;
 
   public PaymentRepository(JdbcTemplate db) {
     this.db = db;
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
       db.queryForObject("SELECT id FROM wallet_schema.wallets WHERE id=? FOR UPDATE", UUID.class, id);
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
     db.update("""
         INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount)
         VALUES(?,?,?,?),(?,?,?,?)
         """, UUID.randomUUID(),operation,source.toString(),amount.negate(),
              UUID.randomUUID(),operation,destination.toString(),amount);
   }
 
   private void adjust(UUID wallet, BigDecimal delta) {
     int current=db.update("UPDATE wallet_schema.wallets SET balance=balance+?,version=version+1 WHERE id=?",delta,wallet);
     int available=db.update("UPDATE wallet_schema.wallet_balances SET available=available+?,updated_at=now() WHERE wallet_id=?",delta,wallet);
     if (current != 1 || available != 1) throw new org.springframework.dao.DataIntegrityViolationException("Incomplete wallet");
   }
 }
 