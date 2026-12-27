package com.rutvik.payment.local;

import com.rutvik.payment.local.domain.Movement;
import com.rutvik.payment.local.domain.PaymentState;
import static com.rutvik.payment.local.PaymentProcessing.requireKey;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.rutvik.payment.local.WalletController.*;
import org.springframework.stereotype.Service;

@Service
public class WalletService {

  private final JdbcTemplate db;
  private final PaymentRepository payments;
  private final PaymentProcessing processing;

   public WalletService(JdbcTemplate db, PaymentRepository payments) {
     this.db = db;
     this.payments = payments;
     this.processing = new PaymentProcessing(payments);
   }
  private UUID owner(Jwt jwt){return UUID.fromString(jwt.getSubject());}
  private void requireOwner(UUID walletId,Jwt jwt) {
    List<UUID> owners=db.query("SELECT owner_id FROM wallet_schema.wallets WHERE id=?", (rs,n)->rs.getObject(1,UUID.class),walletId);
    if(owners.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Wallet not found");
    checkOwner(owners.getFirst(),jwt);
  }
  private void checkOwner(UUID walletOwner, Jwt jwt) {
    if(!walletOwner.equals(owner(jwt))&&!"ADMIN".equals(jwt.getClaimAsString("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Wallet belongs to another user");
  }
  private Map<String,Object> wallet(UUID id){
    try {return db.queryForMap("SELECT id,owner_id,balance,version FROM wallet_schema.wallets WHERE id=?",id);}
    catch(EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Wallet not found");}
  }
  @Transactional
  public Map<String,Object> create(UUID ownerId,Jwt jwt) {
    if(!owner(jwt).equals(ownerId))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Cannot create another user's wallet");
    payments.lockKey(ownerId.toString());
    List<UUID> existing=db.query("SELECT id FROM wallet_schema.wallets WHERE owner_id=?", (rs,n)->rs.getObject(1,UUID.class),ownerId);
    if(!existing.isEmpty())return wallet(existing.getFirst());
    UUID id=UUID.randomUUID();
    db.update("INSERT INTO wallet_schema.wallets(id,owner_id) VALUES(?,?)",id,ownerId);
    db.update("INSERT INTO wallet_schema.wallet_balances(wallet_id) VALUES(?)",id);
    db.update("INSERT INTO wallet_schema.payment_limits(owner_id,daily_limit) VALUES(?,?) ON CONFLICT DO NOTHING",ownerId,new BigDecimal("100000.00"));
    return wallet(id);
  }
  public Map<String,Object> get(UUID id, Jwt jwt) {
    var row = wallet(id);
    checkOwner((UUID)row.get("owner_id"),jwt);
    return row;
  }
  @Transactional
  public Map<String,Object> deposit(UUID id,BigDecimal amount,
      String key,Jwt jwt) {
    requireOwner(id,jwt);MoneyPolicy.requireAmount(amount);requireKey(key);
    payments.lockKey(key);
    List<Map<String,Object>> existing=db.queryForList("SELECT id,wallet_id,amount,created_at FROM transaction_schema.deposits WHERE idempotency_key=?",key);
    if(!existing.isEmpty()){
      Map<String,Object> row=existing.getFirst();
      if(!id.equals(row.get("wallet_id"))||amount.compareTo((BigDecimal)row.get("amount"))!=0)throw new Movement.IdempotencyConflict();
      return row;
    }
    db.queryForMap("SELECT id FROM wallet_schema.wallets WHERE id=? FOR UPDATE",id);
    UUID operation=UUID.randomUUID();
    db.update("INSERT INTO transaction_schema.deposits(id,idempotency_key,wallet_id,amount) VALUES(?,?,?,?)",operation,key,id,amount);
    payments.creditDeposit(operation,id,amount);
    payments.enqueue(operation,"wallet.deposit.completed",id);
    return db.queryForMap("SELECT id,wallet_id,amount,created_at FROM transaction_schema.deposits WHERE id=?",operation);
  }
  @Transactional
  public Map<String,Object> transfer(TransferRequest request, String key, Jwt jwt) {
    requireOwner(request.sourceWallet(),jwt);
    requireKey(key);
    var intent = new Movement(request.sourceWallet(),request.destinationWallet(),request.amount());
    return processing.transfer(intent,"direct-"+key);
  }

  public List<Map<String,Object>> history(UUID id,int page,
      int size,Jwt jwt) {
    requireOwner(id,jwt);if(page<0||size<1||size>100)throw new IllegalArgumentException("Invalid pagination");
    return db.queryForList("SELECT * FROM transaction_schema.transfers WHERE source_wallet=? OR destination_wallet=? ORDER BY created_at DESC,id LIMIT ? OFFSET ?",
      id,id,size,(long)page*size);
  }
  @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
  public Map<String,Object> reconcile(UUID id,Jwt jwt) {
    requireOwner(id,jwt);
    return db.queryForMap("""
        SELECT w.id AS "walletId", w.balance, j.total AS "ledgerBalance",
               w.balance=j.total AND b.available IS NOT DISTINCT FROM w.balance AS reconciled
        FROM wallet_schema.wallets w
        LEFT JOIN wallet_schema.wallet_balances b ON b.wallet_id=w.id
        CROSS JOIN LATERAL (
          SELECT coalesce(sum(amount),0) AS total
          FROM transaction_schema.ledger_entries WHERE account_id=w.id::text
        ) j WHERE w.id=?
        """,id);
  }
  @Transactional
  public Map<String,Object> payment(PaymentRequest request, String key, Jwt jwt) {
    requireOwner(request.sourceWallet(),jwt);
    var intent = new Movement(request.sourceWallet(),request.destinationWallet(),request.amount());
    processing.lockIntent(intent,key);
    wallet(intent.destination());
    return processing.submit(intent,key);
  }

  @Transactional
  public String settle(UUID id) {
    return processing.settle(id);
  }

  @Transactional
  public Map<String,Object> cancel(UUID id,Jwt jwt) {
     paymentGet(id,jwt);
     if(db.update("UPDATE payment_schema.payments SET status='CANCELLED',version=version+1 WHERE id=? AND status='PENDING'",id)==0)
       throw new IllegalStateException("Only pending payments can be cancelled");
     return paymentById(id);
   }
  public List<Map<String,Object>> entries(UUID id,Jwt jwt) {
     requireOwner(id,jwt);
     return db.queryForList("SELECT operation_id,amount,created_at FROM transaction_schema.ledger_entries WHERE account_id=? ORDER BY created_at DESC,id LIMIT 100",id.toString());
   }
  public List<Map<String,Object>> saved(Jwt jwt) {
     return db.queryForList("SELECT wallet_id,nickname FROM wallet_schema.beneficiaries WHERE owner_id=? ORDER BY nickname",owner(jwt));
   }
  public void save(UUID walletId,String nickname,Jwt jwt) {
     if(nickname.isBlank()||nickname.length()>80||owner(jwt).equals(wallet(walletId).get("owner_id")))throw new IllegalArgumentException("Invalid beneficiary");
     db.update("INSERT INTO wallet_schema.beneficiaries(id,owner_id,wallet_id,nickname) VALUES(?,?,?,?) ON CONFLICT(owner_id,wallet_id) DO UPDATE SET nickname=excluded.nickname",UUID.randomUUID(),owner(jwt),walletId,nickname);
   }
   @org.springframework.scheduling.annotation.Scheduled(fixedDelay=900000,initialDelay=30000)
   public void reconcileAll(){
     db.update("""
         INSERT INTO transaction_schema.reconciliation_runs(id,wallet_id,reconciled)
         SELECT gen_random_uuid(),id,reconciled FROM (
         """ + PaymentRepository.RECONCILIATION + ") snapshot");
   }
  public Map<String,Object> paymentGet(UUID id,Jwt jwt) {
    Map<String,Object> row=paymentById(id);requireOwner((UUID)row.get("source_wallet"),jwt);return row;
  }
  @Transactional
  public Map<String,Object> refund(UUID id, Jwt jwt, BigDecimal amount, String requestKey) {
    var payment = payments.lock(id);
    requireOwner((UUID)payment.get("source_wallet"),jwt);
    return processing.refund(id,payment,amount,requestKey);
  }

  public List<Map<String,Object>> payments(UUID walletId,int page,
      int size,Jwt jwt) {
    requireOwner(walletId,jwt);if(page<0||size<1||size>100)throw new IllegalArgumentException("Invalid pagination");
    return db.queryForList("SELECT * FROM payment_schema.payments WHERE source_wallet=? ORDER BY created_at DESC,id LIMIT ? OFFSET ?",walletId,size,(long)page*size);
  }
  private Map<String,Object> paymentById(UUID id){
    try{return db.queryForMap("SELECT * FROM payment_schema.payments WHERE id=?",id);}
    catch(EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Payment not found");}
  }
  public List<Map<String,Object>> queue() {
     return db.queryForList("SELECT status,count(*) jobs,sum(retry_count) retries,avg(extract(epoch from published_at-processing_started_at)) seconds FROM transaction_schema.outbox_events GROUP BY status");
   }
  public Map<String,Object> overview() {
     return db.queryForMap("SELECT (SELECT count(*) FROM auth_schema.accounts) users, count(*) transactions,coalesce(sum(amount) FILTER(WHERE status IN ('COMPLETED','CONFIRMED','PROCESSING','SHIPPED','DELIVERED')),0) volume,count(*) FILTER(WHERE status='FAILED') failed,count(*) FILTER(WHERE status='PENDING') pending FROM payment_schema.payments");
   }

  public byte[] document(UUID id,Jwt jwt) {
     var row=paymentGet(id,jwt);
     return LocalDocument.render("Payment receipt",id,row.get("status").toString(),(BigDecimal)row.get("amount"));
   }

  public List<Map<String,Object>> transactions(UUID walletId,String query,
       java.time.LocalDate from,java.time.LocalDate to,
       int page,Jwt jwt) {
     requireOwner(walletId,jwt);
     if(page<0||from.isAfter(to))throw new IllegalArgumentException("Invalid date range or page");
     return db.queryForList("SELECT operation_id,created_at,amount FROM transaction_schema.ledger_entries WHERE account_id=? AND created_at>=? AND created_at<? AND operation_id::text ILIKE ? ORDER BY created_at DESC,id LIMIT 25 OFFSET ?",walletId.toString(),from,to.plusDays(1),"%"+query+"%",25L*page);
   }
  public String export(UUID id,Jwt jwt) {
     requireOwner(id,jwt);
     var csv=new StringBuilder("reference,timestamp,amount_inr\r\n");
     db.query("SELECT operation_id,created_at,amount FROM transaction_schema.ledger_entries WHERE account_id=? ORDER BY created_at DESC,id LIMIT 10000",
       (org.springframework.jdbc.core.RowCallbackHandler)rs->{csv.append(rs.getString(1)).append(',').append(rs.getString(2)).append(',').append(rs.getBigDecimal(3)).append("\r\n");},id.toString());
     return csv.toString();
   }

   @Transactional
   public Map<String,Object> dispute(UUID id, String reason, Jwt jwt) {
     var row = payments.lock(id);
     requireOwner((UUID) row.get("source_wallet"), jwt);
     if (!PaymentState.refundable(row.get("status"))) {
       throw new IllegalStateException("Only settled payments with a remaining balance can be disputed");
     }
     return payments.open(id, reason);
   }

   public Map<String,Object> disputeStatus(UUID id, Jwt jwt) {
     paymentGet(id, jwt);
     return payments.findDispute(id);
   }

   public List<Map<String,Object>> openDisputes(int page) {
     if (page < 0) throw new IllegalArgumentException("Invalid page");
     return payments.pending(page);
   }

   @Transactional
   public Map<String,Object> resolve(UUID id, Resolution resolution, Jwt jwt) {
     if (!"ADMIN".equals(jwt.getClaimAsString("role"))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
     var dispute = payments.lockDispute(id);
     if (!"OPEN".equals(dispute.get("status"))) throw new IllegalStateException("Already resolved");
     UUID payment = (UUID) dispute.get("payment_id");
     if (resolution.approve() && !"REFUNDED".equals(payments.lock(payment).get("status"))) {
       refund(payment, jwt, null, null);
     }
     return payments.close(id, owner(jwt), resolution.approve() ? "APPROVED" : "REJECTED", resolution.decision());
   }

}
