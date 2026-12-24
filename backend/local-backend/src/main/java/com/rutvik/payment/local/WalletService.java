package com.rutvik.payment.local;

import jakarta.validation.Valid;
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

   public WalletService(JdbcTemplate db, PaymentRepository payments) {
     this.db = db;
     this.payments = payments;
   }
  private UUID owner(Jwt jwt){return UUID.fromString(jwt.getSubject());}
  private void requireOwner(UUID walletId,Jwt jwt) {
    List<UUID> owners=db.query("SELECT owner_id FROM wallet_schema.wallets WHERE id=?", (rs,n)->rs.getObject(1,UUID.class),walletId);
    if(owners.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Wallet not found");
    if(!owners.getFirst().equals(owner(jwt))&&!"ADMIN".equals(jwt.getClaimAsString("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Wallet belongs to another user");
  }
  private Map<String,Object> wallet(UUID id){
    try {return db.queryForMap("SELECT id,owner_id,balance,version FROM wallet_schema.wallets WHERE id=?",id);}
    catch(EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Wallet not found");}
  }
  @Transactional
  public Map<String,Object> create(UUID ownerId,Jwt jwt) {
    if(!owner(jwt).equals(ownerId))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Cannot create another user's wallet");
    lockKey(ownerId.toString());
    List<UUID> existing=db.query("SELECT id FROM wallet_schema.wallets WHERE owner_id=?", (rs,n)->rs.getObject(1,UUID.class),ownerId);
    if(!existing.isEmpty())return wallet(existing.getFirst());
    UUID id=UUID.randomUUID();
    db.update("INSERT INTO wallet_schema.wallets(id,owner_id) VALUES(?,?)",id,ownerId);
    db.update("INSERT INTO wallet_schema.wallet_balances(wallet_id) VALUES(?)",id);
    db.update("INSERT INTO wallet_schema.payment_limits(owner_id,daily_limit) VALUES(?,?) ON CONFLICT DO NOTHING",ownerId,new BigDecimal("100000.00"));
    return wallet(id);
  }
  public Map<String,Object> get(UUID id,Jwt jwt) {requireOwner(id,jwt);return wallet(id);}
  @Transactional
  public Map<String,Object> deposit(UUID id,BigDecimal amount,
      String key,Jwt jwt) {
    requireOwner(id,jwt);positive(amount);key(key);
    lockKey(key);
    List<Map<String,Object>> existing=db.queryForList("SELECT id,wallet_id,amount FROM transaction_schema.deposits WHERE idempotency_key=?",key);
    if(!existing.isEmpty()){
      Map<String,Object> row=existing.getFirst();
      if(!id.equals(row.get("wallet_id"))||amount.compareTo((BigDecimal)row.get("amount"))!=0)throw new IllegalArgumentException("Idempotency key reused");
      return row;
    }
    db.queryForMap("SELECT id FROM wallet_schema.wallets WHERE id=? FOR UPDATE",id);
    UUID operation=UUID.randomUUID();
    db.update("INSERT INTO transaction_schema.deposits(id,idempotency_key,wallet_id,amount) VALUES(?,?,?,?)",operation,key,id,amount);
    db.update("UPDATE wallet_schema.wallets SET balance=balance+?,version=version+1 WHERE id=?",amount,id);
    db.update("UPDATE wallet_schema.wallet_balances SET available=available+?,updated_at=now() WHERE wallet_id=?",amount,id);
    entry(operation,id.toString(),amount);entry(operation,"SYSTEM_CLEARING",amount.negate());
    outbox(operation,"wallet.deposit.completed",id);
    return db.queryForMap("SELECT id,wallet_id,amount,created_at FROM transaction_schema.deposits WHERE id=?",operation);
  }
  @Transactional
  public Map<String,Object> transfer(TransferRequest request,
      String key,Jwt jwt) {
    requireOwner(request.sourceWallet(),jwt);
    key(key);
    return transferInternal(request,"direct-"+key);
  }
  private Map<String,Object> transferInternal(TransferRequest request,String key){
    positive(request.amount());key(key);lockKey(key);
    if(request.sourceWallet().equals(request.destinationWallet()))throw new IllegalArgumentException("Wallets must differ");
    List<Map<String,Object>> existing=db.queryForList("SELECT * FROM transaction_schema.transfers WHERE idempotency_key=?",key);
    if(!existing.isEmpty()){
      Map<String,Object> row=existing.getFirst();
      if(!request.sourceWallet().equals(row.get("source_wallet"))||!request.destinationWallet().equals(row.get("destination_wallet"))
          ||request.amount().compareTo((BigDecimal)row.get("amount"))!=0)throw new IllegalArgumentException("Idempotency key reused");
      return row;
    }
    var funds = payments.lockFunds(request.sourceWallet(), request.destinationWallet());
     MoneyPolicy.authorize(request.amount(), funds.balance(), funds.spent(), funds.dailyLimit());
     UUID operation = UUID.randomUUID();
     payments.post(operation, key, request.sourceWallet(), request.destinationWallet(), request.amount());
     outbox(operation,"wallet.transfer.completed",request.sourceWallet());
    return db.queryForMap("SELECT * FROM transaction_schema.transfers WHERE id=?",operation);
  }
  public List<Map<String,Object>> history(UUID id,int page,
      int size,Jwt jwt) {
    requireOwner(id,jwt);if(page<0||size<1||size>100)throw new IllegalArgumentException("Invalid pagination");
    return db.queryForList("SELECT * FROM transaction_schema.transfers WHERE source_wallet=? OR destination_wallet=? ORDER BY created_at DESC LIMIT ? OFFSET ?",
      id,id,size,page*size);
  }
  @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
  public Map<String,Object> reconcile(UUID id,Jwt jwt) {
    requireOwner(id,jwt);
    BigDecimal balance=(BigDecimal)wallet(id).get("balance");
    BigDecimal ledger=db.queryForObject("SELECT COALESCE(sum(amount),0) FROM transaction_schema.ledger_entries WHERE account_id=?",BigDecimal.class,id.toString());
    return Map.of("walletId",id,"balance",balance,"ledgerBalance",ledger,"reconciled",balance.compareTo(ledger)==0);
  }
  @Transactional
  public Map<String,Object> payment(PaymentRequest request,String key,
      Jwt jwt) {
    requireOwner(request.sourceWallet(),jwt);positive(request.amount());key(key);lockKey(key);
    if(request.sourceWallet().equals(request.destinationWallet()))throw new IllegalArgumentException("Wallets must differ");
    wallet(request.destinationWallet());
    List<Map<String,Object>> existing=db.queryForList("SELECT * FROM payment_schema.payments WHERE idempotency_key=?",key);
    if(!existing.isEmpty()){
      Map<String,Object> row=existing.getFirst();
      if(!request.sourceWallet().equals(row.get("source_wallet"))||!request.destinationWallet().equals(row.get("destination_wallet"))
          ||request.amount().compareTo((BigDecimal)row.get("amount"))!=0)throw new IllegalArgumentException("Idempotency key reused");
      return statusView(row);
    }
    UUID id=UUID.randomUUID();
     db.update("INSERT INTO payment_schema.payments(id,idempotency_key,source_wallet,destination_wallet,amount,status) VALUES(?,?,?,?,?,'PENDING')",
       id,key,request.sourceWallet(),request.destinationWallet(),request.amount());
     outbox(id,"payment.request",request.sourceWallet());
     return statusView(paymentById(id));
   }
   private Map<String,Object> statusView(Map<String,Object> row){
     row.put("statusUrl","/api/v1/payments/"+row.get("id"));
     return row;
   }
   @Transactional
   public String settle(UUID id){
     var payment=payments.lock(id);
     if(!"PENDING".equals(payment.get("status")))return "payment."+payment.get("status");
     try {
       var result=transferInternal(new TransferRequest((UUID)payment.get("source_wallet"),(UUID)payment.get("destination_wallet"),(BigDecimal)payment.get("amount")),"payment-"+id);
       db.update("UPDATE payment_schema.payments SET status='COMPLETED',transfer_id=?,version=version+1 WHERE id=?",result.get("id"),id);
       return "payment.completed";
     } catch(IllegalStateException declined){
       db.update("UPDATE payment_schema.payments SET status='FAILED',version=version+1 WHERE id=?",id);
       return "payment.failed";
     }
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
     return db.queryForList("SELECT operation_id,amount,created_at FROM transaction_schema.ledger_entries WHERE account_id=? ORDER BY created_at DESC LIMIT 100",id.toString());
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
     db.update("INSERT INTO transaction_schema.reconciliation_runs(id,wallet_id,reconciled) SELECT gen_random_uuid(),w.id,w.balance=coalesce(sum(l.amount),0) FROM wallet_schema.wallets w LEFT JOIN transaction_schema.ledger_entries l ON l.account_id=w.id::text GROUP BY w.id");
   }
  public Map<String,Object> paymentGet(UUID id,Jwt jwt) {
    Map<String,Object> row=paymentById(id);requireOwner((UUID)row.get("source_wallet"),jwt);return row;
  }
  @Transactional
  public Map<String,Object> refund(UUID id,Jwt jwt,
       BigDecimal amount,
       String requestKey) {
     var payment=payments.lock(id);
     requireOwner((UUID)payment.get("source_wallet"),jwt);
     if(amount!=null&&(requestKey==null||requestKey.isBlank()||requestKey.length()>120))
       throw new IllegalArgumentException("Partial refund requires Idempotency-Key");
     String key=amount==null?"remaining":"partial-"+requestKey;
     var existing=db.queryForList("SELECT * FROM payment_schema.refunds WHERE payment_id=? AND request_key=?",id,key);
     if(!existing.isEmpty()){
       var prior=existing.getFirst();
       if(amount!=null&&amount.compareTo((BigDecimal)prior.get("amount"))!=0)throw new IllegalArgumentException("Key reused with changed amount");
       return prior;
     }
     if(!Set.of("COMPLETED","PARTIALLY_REFUNDED").contains(payment.get("status")))throw new IllegalStateException("Payment not refundable");
     BigDecimal paid=(BigDecimal)payment.get("amount");
     BigDecimal reversed=payments.refunded(id);
     BigDecimal value=MoneyPolicy.refund(paid,reversed,amount);
     UUID refund=UUID.randomUUID();
     var reverse=transferInternal(new TransferRequest((UUID)payment.get("destination_wallet"),(UUID)payment.get("source_wallet"),value),"refund-"+refund);
     db.update("INSERT INTO payment_schema.refunds(id,payment_id,transfer_id,amount,status,request_key) VALUES(?,?,?,?,'COMPLETED',?)",refund,id,reverse.get("id"),value,key);
     String status=reversed.add(value).compareTo(paid)==0?"REFUNDED":"PARTIALLY_REFUNDED";
     db.update("UPDATE payment_schema.payments SET status=?,version=version+1 WHERE id=?",status,id);
     return db.queryForMap("SELECT * FROM payment_schema.refunds WHERE id=?",refund);
   }
  public List<Map<String,Object>> payments(UUID walletId,int page,
      int size,Jwt jwt) {
    requireOwner(walletId,jwt);if(page<0||size<1||size>100)throw new IllegalArgumentException("Invalid pagination");
    return db.queryForList("SELECT * FROM payment_schema.payments WHERE source_wallet=? ORDER BY created_at DESC LIMIT ? OFFSET ?",walletId,size,page*size);
  }
  private Map<String,Object> paymentById(UUID id){
    try{return db.queryForMap("SELECT * FROM payment_schema.payments WHERE id=?",id);}
    catch(EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Payment not found");}
  }
  private void entry(UUID operation,String account,BigDecimal amount){
    db.update("INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount) VALUES(?,?,?,?)",
      UUID.randomUUID(),operation,account,amount);
  }
  private void outbox(UUID operation,String topic,UUID owner){
    db.update("INSERT INTO transaction_schema.outbox_events(id,topic,event_key,payload) VALUES(?,?,?,jsonb_build_object('ownerId',?::text,'operationId',?::text))",
      UUID.randomUUID(),topic,operation.toString(),wallet(owner).get("owner_id").toString(),operation.toString());
  }
  private void positive(BigDecimal amount){MoneyPolicy.requireAmount(amount);}
  private void key(String key){if(key==null||key.isBlank()||key.length()>255)throw new IllegalArgumentException("Valid Idempotency-Key required");}
  private void lockKey(String key){
     db.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",key);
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
     db.query("SELECT operation_id,created_at,amount FROM transaction_schema.ledger_entries WHERE account_id=? ORDER BY created_at DESC LIMIT 10000",
       (org.springframework.jdbc.core.RowCallbackHandler)rs->{csv.append(rs.getString(1)).append(',').append(rs.getString(2)).append(',').append(rs.getBigDecimal(3)).append("\r\n");},id.toString());
     return csv.toString();
   }

   @Transactional
   public Map<String,Object> dispute(UUID id, String reason, Jwt jwt) {
     var row = payments.lock(id);
     requireOwner((UUID) row.get("source_wallet"), jwt);
     if (!Set.of("COMPLETED","PARTIALLY_REFUNDED").contains(row.get("status"))) {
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
