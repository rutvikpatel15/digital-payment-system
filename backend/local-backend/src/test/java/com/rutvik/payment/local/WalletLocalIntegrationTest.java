package com.rutvik.payment.local;

import java.math.BigDecimal;
import java.util.*;
 import com.fasterxml.jackson.databind.JsonNode;
 import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
 import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc(
    print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@SpringBootTest @ActiveProfiles("test")
class WalletLocalIntegrationTest {
  @Test
  void browserPreflightAllowsOnlyLocalSite() throws Exception {
    String origin = "http://localhost:5181";
    mvc.perform(options("/api/v1/auth/login")
            .header("Origin", origin)
            .header("Access-Control-Request-Method", "POST")
            .header("Access-Control-Request-Headers", "content-type,authorization,idempotency-key"))
        .andExpect(status().isOk())
        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
            .string("Access-Control-Allow-Origin", origin));
    mvc.perform(options("/api/v1/auth/login")
            .header("Origin", "https://unrelated.example")
            .header("Access-Control-Request-Method", "POST"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
  }

  @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
  @Autowired org.springframework.transaction.support.TransactionTemplate transactions;

  @Test
  void profileCacheAndRefreshSessionsFollowChanges() throws Exception {
    String email = UUID.randomUUID()+"@example.test";
    String password = UUID.randomUUID().toString();
    var active = call(null,"/auth/register",Map.of("email",email,"password",password),200);
    var refresh = Map.of("refreshToken",active.required("refreshToken").asText());
    var next = call(null,"/auth/refresh",refresh,200);
    call(null,"/auth/refresh",refresh,401);
    String auth = "Bearer "+next.required("accessToken").asText();
    String path = "/users/"+call(auth,"/auth/me",null,200).required("id").asText();
    call(auth,path,null,200);
    mvc.perform(put("/api/v1"+path).header("Authorization",auth).contentType("application/json")
        .content(json.writeValueAsBytes(Map.of("displayName","Updated Customer","phone","1234567890"))))
        .andExpect(status().isOk());
    assertThat(call(auth,path,null,200).required("display_name").asText()).isEqualTo("Updated Customer");
    assertThat(call(auth,path+"/notifications",null,200).isArray()).isTrue();
    var sessions = call(auth,"/auth/sessions",null,200);
    assertThat(sessions.size()).isEqualTo(1);
    String updated = UUID.randomUUID().toString();
    call(auth,"/auth/password",Map.of("currentPassword",password,"newPassword",updated),200);
    assertThat(call(auth,"/auth/sessions",null,200).size()).isZero();
    call(null,"/auth/refresh",Map.of("refreshToken",next.required("refreshToken").asText()),401);
    call(null,"/auth/login",Map.of("email",email,"password",password),401);
    var login = call(null,"/auth/login",Map.of("email",email,"password",updated),200);
    String current = "Bearer "+login.required("accessToken").asText();
    String id = call(current,"/auth/sessions",null,200).get(0).required("id").asText();
    mvc.perform(delete("/api/v1/auth/sessions/"+id).header("Authorization",current)).andExpect(status().isOk());
    assertThat(call(current,"/auth/sessions",null,200).size()).isZero();
  }

  @Test @Transactional
  
  void demoSeedIsRepeatableAndAdminReportsAreProtected() throws Exception {
    var seed = new DemoSeed(db,passwords,transactions);
    String password = UUID.randomUUID().toString();
    org.springframework.test.util.ReflectionTestUtils.setField(seed,"demoPassword",password);
    org.springframework.test.util.ReflectionTestUtils.setField(seed,"adminPassword",password);
    seed.run();
    seed.run();
    assertThat(db.queryForObject("SELECT count(*) FROM auth_schema.accounts WHERE email LIKE '%@payment.local'",
        Integer.class)).isEqualTo(11);
    var session = call(null,"/auth/login",Map.of("email","admin@payment.local","password",password),200);
    String auth = "Bearer "+session.required("accessToken").asText();
    assertThat(call(auth,"/auth/me",null,200).required("role").asText()).isEqualTo("ADMIN");
    for (String report : List.of("accounts","analytics","refunds","overview","queue","reconciliation","disputes")) {
      call(null,"/admin/"+report,null,401);
      assertThat(call(auth,"/admin/"+report,null,200).isNull()).isFalse();
    }
    UUID a=user(), b=user();
    var source=(UUID)wallets.create(a,jwt(a)).get("id");
    var dest=(UUID)wallets.create(b,jwt(b)).get("id");
    wallets.save(dest,"test recipient",jwt(a));
    assertThat(wallets.saved(jwt(a))).hasSize(1);
    wallets.deposit(source,BigDecimal.TEN,"deposit-"+a,jwt(a));
    var request=new WalletController.PaymentRequest(source,dest,BigDecimal.TEN);
    UUID cancelled=(UUID)wallets.payment(request,"cancel-"+a,jwt(a)).get("id");
    assertThat(wallets.cancel(cancelled,jwt(a))).containsEntry("status","CANCELLED");
    settlement.settle(cancelled);
    assertThat(wallets.get(source,jwt(a))).containsEntry("balance",new BigDecimal("10.00"));
    UUID id=(UUID)wallets.payment(request,"settle-"+a,jwt(a)).get("id");
    settlement.settle(id);
    var refund=wallets.refund(id,jwt(a),BigDecimal.ONE,"one");
    assertThat(wallets.refund(id,jwt(a),BigDecimal.ONE,"one").get("id")).isEqualTo(refund.get("id"));
    var dispute=wallets.dispute(id,new WalletController.DisputeRequest("Incorrect payment"),jwt(a));
    assertThat(wallets.disputeStatus(id,jwt(a))).containsEntry("status","OPEN");
    var resolved=call(auth,"/admin/disputes/"+dispute.get("id")+"/resolve",
        Map.of("approve",true,"decision","Verified"),200);
    assertThat(resolved.required("status").asText()).isEqualTo("APPROVED");
    assertThat(wallets.paymentGet(id,jwt(a))).containsEntry("status","REFUNDED");
    assertThat(wallets.get(source,jwt(a))).containsEntry("balance",new BigDecimal("10.00"));
    var failed=(UUID)wallets.payment(new WalletController.PaymentRequest(source,dest,new BigDecimal("11")),
        "declined-"+a,jwt(a)).get("id");
    assertThat(settlement.settle(failed)).isEqualTo("payment.failed");
    assertThat(call(auth,"/admin/overview",null,200).required("failed").asLong()).isPositive();
    assertThat(call(auth,"/payments/"+failed,null,200).required("status").asText()).isEqualTo("FAILED");
    assertThat(call(auth,"/admin/refunds",null,200).toString()).contains(refund.get("id").toString());
    db.update("INSERT INTO transaction_schema.outbox_events(id,topic,event_key,payload,status,retry_count) VALUES (?, 'qa.dead', ?, '{}'::jsonb, 'DEAD_LETTER',6)",
        UUID.randomUUID(),a.toString());
    assertThat(call(auth,"/admin/queue",null,200).toString()).contains("DEAD_LETTER");
    assertThat(wallets.export(source,jwt(a))).contains("10.00");
    assertThat(wallets.payments(source,0,1,jwt(a))).hasSize(1);
    assertThat(wallets.history(source,0,10,jwt(a))).hasSize(3);
    settlement.reconcileAll();
    assertThat(call(auth,"/admin/reconciliation",null,200).required("mismatches").asInt()).isZero();
  }

  @Test
  void failedDeliveryBacksOffAndRequiresExplicitRecoveryAfterSixAttempts() {
    UUID recipient = user();
    UUID id = UUID.randomUUID();
    String table = "transaction_schema.outbox_events";
    db.update("INSERT INTO "+table+"(id,topic,event_key,payload) VALUES(?, 'qa.delivery', ?, '{}'::jsonb)",
        id, id.toString());
    for (int attempt = 1; attempt <= 6; attempt++) {
      // Only move the synthetic row forward. Production retry intervals stay unchanged.
      db.update("UPDATE "+table+" SET available_at=now()-interval '1 day' WHERE id=?", id);
      events.deliver();
      var row = db.queryForMap("SELECT status,retry_count,extract(epoch from available_at-processing_started_at) AS delay FROM "
          +table+" WHERE id=?", id);
      assertThat(row.get("status")).isEqualTo(attempt == 6 ? "DEAD_LETTER" : "RETRY");
      assertThat(row.get("retry_count")).isEqualTo(attempt);
      assertThat(((Number)row.get("delay")).doubleValue()).isGreaterThanOrEqualTo(1 << attempt);
    }
    db.update("UPDATE "+table+" SET available_at=now() WHERE id=?", id);
    events.deliver();
    assertThat(db.queryForObject("SELECT status FROM "+table+" WHERE id=?",String.class,id)).isEqualTo("DEAD_LETTER");
    db.update("UPDATE "+table+" SET payload=jsonb_build_object('ownerId',?::text),status='RETRY' WHERE id=?",
        recipient.toString(),id);
    events.deliver();
    events.deliver();
    assertThat(db.queryForObject("SELECT status FROM "+table+" WHERE id=?",String.class,id)).isEqualTo("SUCCESS");
    assertThat(db.queryForObject("SELECT count(*) FROM notification_schema.notifications WHERE event_key=? AND owner_id=?",
        Integer.class,id.toString(),recipient)).isEqualTo(1);
  }

  @org.junit.jupiter.api.AfterAll
  static void finishCommittedNotifications(@Autowired LocalEvents delivery, @Autowired JdbcTemplate database) {
    // The test profile delays scheduled work for an hour. Drain committed test events before closing.
    for (int pass=0; pass<100; pass++) {
      int ready=database.queryForObject("SELECT count(*) FROM transaction_schema.outbox_events WHERE status='PENDING'",Integer.class);
      if (ready==0) return;
      delivery.deliver();
    }
    fail("Pending test notifications remain after 100 batches");
  }

  @Autowired JdbcTemplate db;
  @Autowired WalletController wallets;
  @Test @Transactional
  void retiredIntentBlocksDelayedSubmissions() throws Exception {
    String first="Bearer "+call(null,"/auth/register",Map.of("email",UUID.randomUUID()+"@example.test",
        "password",UUID.randomUUID().toString()),200).required("accessToken").asText();
    String other="Bearer "+call(null,"/auth/register",Map.of("email",UUID.randomUUID()+"@example.test",
        "password",UUID.randomUUID().toString()),200).required("accessToken").asText();
    String source=call(first,"/wallets?ownerId="+call(first,"/auth/me",null,200).required("id").asText(),
        Map.of(),200).required("id").asText();
    String dest=call(other,"/wallets?ownerId="+call(other,"/auth/me",null,200).required("id").asText(),
        Map.of(),200).required("id").asText();
    String checkout="/wallets/"+source+"/checkout";
    call(other,checkout,null,403);
    assertThat(call(first,checkout,null,200).size()).isZero();
    String key=UUID.randomUUID().toString();
    String body=json.writeValueAsString(Map.of("sourceWallet",source,"destinationWallet",dest,"amount",10));
    mvc.perform(put("/api/v1/payments/checkout").header("Authorization",first)
        .header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isOk());
    assertThat(call(first,checkout,null,200).get(0).required("intent_id").asText()).isEqualTo(key);
    mvc.perform(delete("/api/v1"+checkout).header("Authorization",other)
        .header("Idempotency-Key",key)).andExpect(status().isForbidden());
    mvc.perform(delete("/api/v1"+checkout).header("Authorization",first)
        .header("Idempotency-Key",key)).andExpect(status().isNoContent());
    mvc.perform(post("/api/v1/payments").header("Authorization",first)
        .header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isConflict());
    mvc.perform(put("/api/v1/payments/checkout").header("Authorization",first)
        .header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isConflict());
    assertThat(call(first,checkout,null,200).size()).isZero();
  }

  @Test @Transactional
  void browserCheckoutAndPrivateFinancialResources() throws Exception {
    String first="Bearer "+call(null,"/auth/register",Map.of("email",UUID.randomUUID()+"@example.test",
        "password",UUID.randomUUID().toString()),200).required("accessToken").asText();
    String other="Bearer "+call(null,"/auth/register",Map.of("email",UUID.randomUUID()+"@example.test",
        "password",UUID.randomUUID().toString()),200).required("accessToken").asText();
    String source=call(first,"/wallets?ownerId="+call(first,"/auth/me",null,200).required("id").asText(),
        Map.of(),200).required("id").asText();
    String dest=call(other,"/wallets?ownerId="+call(other,"/auth/me",null,200).required("id").asText(),
        Map.of(),200).required("id").asText();
    call(first,"/beneficiaries?walletId="+dest+"&nickname=River",Map.of(),200);
    String checkout="/wallets/"+source+"/checkout";
    call(other,checkout,null,403);
    assertThat(call(first,checkout,null,200).size()).isZero();
    String key=UUID.randomUUID().toString();
    String body=json.writeValueAsString(Map.of("sourceWallet",source,"destinationWallet",dest,"amount",10));
    mvc.perform(put("/api/v1/payments/checkout").header("Authorization",first)
        .header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isOk());
    assertThat(call(first,checkout,null,200).get(0).required("intent_id").asText()).isEqualTo(key);
    mvc.perform(post("/api/v1/payments").header("Authorization",first)
        .header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isAccepted());
    mvc.perform(delete("/api/v1"+checkout).header("Authorization",first)
        .header("Idempotency-Key",key)).andExpect(status().isConflict());
    var id=call(first,checkout,null,200).get(0).required("payment_id").asText();
    assertThat(settlement.settle(UUID.fromString(id))).isEqualTo("payment.failed");
    String refunds="/payments/"+id+"/refunds";
    call(other,refunds,null,403);
    call(first,refunds+"?size=101",null,400);
    assertThat(call(first,refunds,null,200).required("remainingRefundable").decimalValue()).isZero();
    mvc.perform(delete("/api/v1/beneficiaries/"+dest).header("Authorization",other)).andExpect(status().isNotFound());
    assertThat(call(first,"/beneficiaries",null,200).size()).isOne();
    mvc.perform(delete("/api/v1/beneficiaries/"+dest).header("Authorization",first)).andExpect(status().isNoContent());
    assertThat(call(first,"/beneficiaries",null,200).size()).isZero();
    for(String path:List.of("accounts","queue","reconciliation","overview","refunds","disputes","analytics"))
      call(first,"/admin/"+path,null,403);
  }

  private Jwt jwt(UUID user){return Jwt.withTokenValue("synthetic").header("alg","none").subject(user.toString()).claim("role","CUSTOMER").build();}
  private UUID user(){
    UUID id=UUID.randomUUID();
    db.update("INSERT INTO auth_schema.accounts(id,email,password_hash,role) VALUES(?,?,?,'CUSTOMER')",id,id+"@test.local","test-hash");
    db.update("INSERT INTO user_schema.user_profiles(id,display_name) VALUES(?,'Test Customer')",id);
    return id;
  }
  @Test @Transactional
  void depositAndTransferHaveBalancedLedgerAndRejectDuplicatePayload(){
    UUID a=user(),b=user();
    UUID source=(UUID)wallets.create(a,jwt(a)).get("id");
    UUID target=(UUID)wallets.create(b,jwt(b)).get("id");
    wallets.deposit(source,new BigDecimal("20.00"),"deposit-"+a,jwt(a));
    wallets.transfer(new WalletController.TransferRequest(source,target,new BigDecimal("7.00")),"transfer-"+a,jwt(a));
    assertThat((BigDecimal)wallets.get(source,jwt(a)).get("balance")).isEqualByComparingTo("13.00");
    assertThat((BigDecimal)wallets.get(target,jwt(b)).get("balance")).isEqualByComparingTo("7.00");
    assertThat(wallets.reconcile(source,jwt(a)).get("reconciled")).isEqualTo(true);
    assertThat(db.queryForObject("SELECT count(*) FROM (SELECT operation_id FROM transaction_schema.ledger_entries GROUP BY operation_id HAVING sum(amount)<>0) x",Integer.class)).isZero();
    assertThatThrownBy(()->wallets.deposit(source,new BigDecimal("21.00"),"deposit-"+a,jwt(a))).isInstanceOf(IllegalArgumentException.class);
  }
  @Test
  void concurrentTransfersCannotCreateNegativeBalance() throws Exception {
    UUID a=user(),b=user();
    UUID source=(UUID)wallets.create(a,jwt(a)).get("id");
    UUID target=(UUID)wallets.create(b,jwt(b)).get("id");
    wallets.deposit(source,new BigDecimal("10.00"),"seed-"+a,jwt(a));
    ExecutorService workers=Executors.newFixedThreadPool(8);
    try {
      List<Future<Boolean>> results=new ArrayList<>();
      for(int i=0;i<20;i++){
        String key="parallel-"+a+"-"+i;
        results.add(workers.submit(()->{
          try {wallets.transfer(new WalletController.TransferRequest(source,target,BigDecimal.ONE),key,jwt(a));return true;}
          catch(IllegalStateException insufficient){return false;}
        }));
      }
      int successes=0;for(Future<Boolean> result:results)if(result.get(20,TimeUnit.SECONDS))successes++;
      assertThat(successes).isEqualTo(10);
      assertThat((BigDecimal)wallets.get(source,jwt(a)).get("balance")).isEqualByComparingTo("0.00");
      assertThat((BigDecimal)wallets.get(target,jwt(b)).get("balance")).isEqualByComparingTo("10.00");
      assertThat(wallets.reconcile(source,jwt(a)).get("reconciled")).isEqualTo(true);
    } finally {workers.shutdownNow();}
  }

   @Autowired LocalEvents events;
   @Test void expiredClaimRecoversOnce(){
     UUID a=user(),b=user();
     UUID source=(UUID)wallets.create(a,jwt(a)).get("id"),destination=(UUID)wallets.create(b,jwt(b)).get("id");
     wallets.deposit(source,BigDecimal.TEN,"fund-"+a,jwt(a));
     var request=new WalletController.PaymentRequest(source,destination,BigDecimal.ONE);
     UUID id=(UUID)wallets.payment(request,"pay-"+a,jwt(a)).get("id");
     assertThat(wallets.payment(request,"pay-"+a,jwt(a)).get("id")).isEqualTo(id);
     db.update("UPDATE transaction_schema.outbox_events SET status='PROCESSING',lease_expires_at=now()-interval '1 minute' WHERE event_key=?",id.toString());
     events.deliver();
     events.deliver();
     assertThat(wallets.paymentGet(id,jwt(a)).get("status")).isEqualTo("COMPLETED");
     assertThat((BigDecimal)wallets.get(source,jwt(a)).get("balance")).isEqualByComparingTo("9");
     assertThatThrownBy(()->wallets.get(source,jwt(b))).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
   }
 
   @Autowired org.springframework.test.web.servlet.MockMvc mvc;
   @Autowired com.fasterxml.jackson.databind.ObjectMapper json;
   @Test void registrationProtectsPrivateAndAdminResources() throws Exception {
     String body=json.writeValueAsString(Map.of("email",UUID.randomUUID()+"@example.test","password",UUID.randomUUID().toString()));
     var response=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/register")
       .contentType("application/json").content(body)).andReturn().getResponse();
     assertThat(response.getStatus()).isEqualTo(200);
     String bearer="Bearer "+json.readTree(response.getContentAsString()).get("accessToken").asText();
     assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/me")).andReturn().getResponse().getStatus()).isEqualTo(401);
     assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/me").header("Authorization",bearer)).andReturn().getResponse().getStatus()).isEqualTo(200);
     assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/queue").header("Authorization",bearer)).andReturn().getResponse().getStatus()).isEqualTo(403);
   }
   @org.junit.jupiter.api.TestFactory
   java.util.stream.Stream<org.junit.jupiter.api.DynamicTest> localLoad(){
     if(!Boolean.getBoolean("local.load"))return java.util.stream.Stream.empty();
     return java.util.stream.IntStream.of(10,50,100,500).mapToObj(n->
       org.junit.jupiter.api.DynamicTest.dynamicTest("synthetic requests "+n,()->measure(n)));
   }
   private int outstandingEvents() {
     return db.queryForObject(
         "SELECT count(*) FROM transaction_schema.outbox_events WHERE status IN ('PENDING','PROCESSING','RETRY')",
         Integer.class);
   }

   private void measure(int n) throws Exception {
     UUID a=user(),b=user();
     UUID source=(UUID)wallets.create(a,jwt(a)).get("id"),dest=(UUID)wallets.create(b,jwt(b)).get("id");
     wallets.deposit(source,BigDecimal.valueOf(n),"load-seed-"+a,jwt(a));
     int limit=Math.min(n,100);
     long[] latency=new long[n];
     long started=System.nanoTime();
     try(var pool=Executors.newFixedThreadPool(limit,Thread.ofVirtual().factory())){
       List<Future<UUID>> calls=new ArrayList<>();
       for(int k=0;k<n;k++){
         final int i=k;
         calls.add(pool.submit(()->{
           long before=System.nanoTime();
           UUID reference=(UUID)wallets.payment(new WalletController.PaymentRequest(source,dest,BigDecimal.ONE),"load-"+a+"-"+i,jwt(a)).get("id");
           latency[i]=(System.nanoTime()-before)/1000;
           return reference;
         }));
       }
       var ids=new HashSet<UUID>();
       for(var call:calls)ids.add(call.get(120,TimeUnit.SECONDS));
       assertThat(ids).hasSize(n);
       long accepted=System.nanoTime();
       for(int pass=0;pass<n+5;pass++){
         events.deliver();
         if (outstandingEvents() == 0) break;
       }
       assertThat(outstandingEvents()).as("outbox backlog after load").isZero();
       assertThat(db.queryForObject(
           "SELECT count(*) FROM payment_schema.payments WHERE source_wallet=? AND status='COMPLETED'",
           Integer.class, source)).isEqualTo(n);
       System.out.println("queue_drain_ms="+(System.nanoTime()-accepted)/1000000);
       assertThat((BigDecimal)wallets.get(dest,jwt(b)).get("balance")).isEqualByComparingTo(BigDecimal.valueOf(n));
       assertThat(wallets.reconcile(source,jwt(a)).get("reconciled")).isEqualTo(true);
       assertThat(wallets.reconcile(dest,jwt(b)).get("reconciled")).isEqualTo(true);
     }
     long elapsed=System.nanoTime()-started;
     Arrays.sort(latency);
     System.out.printf(Locale.ROOT,"requests=%d concurrency=%d avg_us=%.1f p50_us=%d p95_us=%d p99_us=%d completed_per_sec=%.2f batch_ms=%d heap_bytes=%d%n",
       n,limit,Arrays.stream(latency).average().orElseThrow(),latency[(n-1)/2],latency[(95*n-1)/100],latency[(99*n-1)/100],
       1e9*n/elapsed,elapsed/1000000,Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory());
   }
 
   @Autowired WalletService settlement;
 
   @Test @Transactional
   void disputeApprovalReversesOnlyTheRemainder() {
     UUID a=user(), b=user(), admin=user();
     db.update("UPDATE auth_schema.accounts SET role='ADMIN' WHERE id=?",admin);
     var actor=Jwt.withTokenValue("synthetic").header("alg","none").subject(admin.toString()).claim("role","ADMIN").build();
     UUID source=(UUID)wallets.create(a,jwt(a)).get("id");
     UUID target=(UUID)wallets.create(b,jwt(b)).get("id");
     wallets.deposit(source,BigDecimal.TEN,"deposit-"+a,jwt(a));
     UUID id=(UUID)wallets.payment(new WalletController.PaymentRequest(source,target,BigDecimal.TEN),"pay-"+a,jwt(a)).get("id");
     assertThat(settlement.settle(id)).isEqualTo("payment.completed");
     wallets.refund(id,jwt(a),BigDecimal.ONE,"partial");
     UUID dispute=(UUID)wallets.dispute(id,new WalletController.DisputeRequest("Duplicate charge"),jwt(a)).get("id");
     var decision=new WalletController.Resolution(true,"Approved after review");
     assertThat(wallets.resolve(dispute,decision,actor)).containsEntry("status","APPROVED");
     assertThat(wallets.paymentGet(id,jwt(a))).containsEntry("status","REFUNDED");
     assertThat((BigDecimal)wallets.get(source,jwt(a)).get("balance")).isEqualByComparingTo(BigDecimal.TEN);
     assertThat(wallets.reconcile(target,jwt(b))).containsEntry("reconciled",true);
     assertThat(db.queryForObject("SELECT count(*) FROM payment_schema.refunds WHERE payment_id=?",Integer.class,id)).isEqualTo(2);
   }
 
   private JsonNode call(String auth, String path, Object body, int expected) throws Exception {
     var request = body == null ? get("/api/v1"+path) : post("/api/v1"+path)
         .header("Idempotency-Key",UUID.randomUUID().toString())
         .contentType("application/json").content(json.writeValueAsBytes(body));
     if (auth != null) request.header("Authorization",auth);
     byte[] response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray();
     return response.length == 0 ? json.nullNode() : json.readTree(response);
   }
 
   @Test void customerJourneyThroughSecurityFilters() throws Exception {
     var credentials = Map.of("email",UUID.randomUUID()+"@example.test","password",UUID.randomUUID().toString());
     call(null,"/auth/register",credentials,200);
     var session = call(null,"/auth/login",credentials,200);
     String auth = "Bearer "+session.required("accessToken").asText();
     String customer = call(auth,"/auth/me",null,200).required("id").asText();
 
     String source = call(auth,"/wallets?ownerId="+customer,Map.of(),200).required("id").asText();
     UUID other=user();
     UUID recipient=(UUID)wallets.create(other,jwt(other)).get("id");
     call(auth,"/wallets/"+source+"/deposits?amount=25",Map.of(),200);
     var accepted=call(auth,"/payments",Map.of("sourceWallet",source,"destinationWallet",recipient,"amount",10),202);
     String path="/payments/"+accepted.required("id").asText();
     assertThat(accepted.required("statusUrl").asText()).isEqualTo("/api/v1"+path);
     for(int n=0;n<20 && "PENDING".equals(call(auth,path,null,200).path("status").asText());n++) events.deliver();
     assertThat(call(auth,path,null,200).required("status").asText()).isEqualTo("COMPLETED");
     assertThat(call(auth,"/wallets/"+source,null,200).required("balance").decimalValue()).isEqualByComparingTo("15");
     assertThat(call(auth,"/wallets/"+source+"/ledger",null,200).size()).isEqualTo(2);
     assertThat(db.queryForObject("""
         SELECT sum(l.amount) FROM transaction_schema.ledger_entries l
         JOIN payment_schema.payments p ON p.transfer_id=l.operation_id WHERE p.id=?
         """,BigDecimal.class,UUID.fromString(accepted.get("id").asText()))).isEqualByComparingTo("0");
 
     byte[] pdf=mvc.perform(get("/api/v1"+path+"/document").header("Authorization",auth))
         .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
     assertThat(new String(pdf,java.nio.charset.StandardCharsets.ISO_8859_1)).startsWith("%PDF");
 
     call(auth,path+"/refund",Map.of(),200);
     assertThat(call(auth,path,null,200).required("status").asText()).isEqualTo("REFUNDED");
     assertThat(call(auth,"/wallets/"+source,null,200).required("balance").decimalValue()).isEqualByComparingTo("25");
 
     var refresh=Map.of("refreshToken",session.required("refreshToken").asText());
     call(auth,"/auth/logout",refresh,200);
     call(null,"/auth/refresh",refresh,401);
   }
   @Test @Transactional
  void duplicateTransfersMustMatchBothWalletsAndAmount() {
    UUID owner = user(), recipient = user(), third = user();
    UUID source = (UUID) wallets.create(owner, jwt(owner)).get("id");
    UUID target = (UUID) wallets.create(recipient, jwt(recipient)).get("id");
    UUID other = (UUID) wallets.create(third, jwt(third)).get("id");
    String key = UUID.randomUUID().toString();
    wallets.deposit(source, BigDecimal.TEN, key, jwt(owner));
    var transfer = new WalletController.TransferRequest(source, target, BigDecimal.ONE);
    var first = wallets.transfer(transfer, key, jwt(owner));
    assertThat(wallets.transfer(transfer, key, jwt(owner)).get("id")).isEqualTo(first.get("id"));
    for (var changed : List.of(
        new WalletController.TransferRequest(source, other, BigDecimal.ONE),
        new WalletController.TransferRequest(other, target, BigDecimal.ONE),
        new WalletController.TransferRequest(source, target, BigDecimal.TEN))) {
      var actor = changed.sourceWallet().equals(other) ? jwt(third) : jwt(owner);
      assertThatThrownBy(() -> wallets.transfer(changed, key, actor)).isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> wallets.deposit(target, BigDecimal.TEN, key, jwt(recipient))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> wallets.deposit(source, BigDecimal.ONE, key, jwt(owner))).isInstanceOf(IllegalArgumentException.class);
    assertThat((BigDecimal)wallets.get(source,jwt(owner)).get("balance")).isEqualByComparingTo("9");
  }

  @Test @Transactional
  void rejectInvalidWalletRequestsWithoutMovingMoney() {
    UUID owner = user(), recipient = user();
    var actor = jwt(owner);
    UUID source = (UUID) wallets.create(owner, actor).get("id");
    UUID target = (UUID) wallets.create(recipient, jwt(recipient)).get("id");
    assertThat(wallets.create(owner,actor).get("id")).isEqualTo(source);
    for (String key : Arrays.asList(null, " ", "k".repeat(256))) {
      assertThatThrownBy(() -> wallets.deposit(source, BigDecimal.ONE, key, actor)).isInstanceOf(IllegalArgumentException.class);
    }
    for (String nickname : List.of(" ", "n".repeat(81))) {
      assertThatThrownBy(() -> wallets.save(target, nickname, actor)).isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> wallets.save(source,"Self",actor)).isInstanceOf(IllegalArgumentException.class);
    for (int[] range : List.of(new int[]{-1,1}, new int[]{0,0}, new int[]{0,101})) {
      assertThatThrownBy(() -> wallets.payments(source,range[0],range[1],actor)).isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> wallets.history(source,range[0],range[1],actor)).isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> wallets.transfer(new WalletController.TransferRequest(source,source,BigDecimal.ONE),"self",actor)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> wallets.payment(new WalletController.PaymentRequest(source,source,BigDecimal.ONE),"self",actor)).isInstanceOf(IllegalArgumentException.class);
    var request=new WalletController.PaymentRequest(source,target,BigDecimal.ONE);
    UUID id=(UUID)wallets.payment(request,"queued",actor).get("id");
    assertThatThrownBy(() -> wallets.payment(new WalletController.PaymentRequest(source,target,BigDecimal.TEN),"queued",actor)).isInstanceOf(IllegalArgumentException.class);
    for (String key : Arrays.asList(null, " ", "k".repeat(121))) {
      assertThatThrownBy(() -> wallets.refund(id,actor,BigDecimal.ONE,key)).isInstanceOf(IllegalArgumentException.class);
    }
    wallets.cancel(id,actor);
    assertThatThrownBy(() -> wallets.cancel(id,actor)).isInstanceOf(IllegalStateException.class);
    assertThat(wallets.saved(actor)).isEmpty();
    assertThat((BigDecimal)wallets.get(source,actor).get("balance")).isEqualByComparingTo("0");
  }

  @Test
  @Transactional
  void passwordChangeInvalidatesAllRemainingSessions() throws Exception {
    String email = UUID.randomUUID()+"@example.test";
    String password = UUID.randomUUID().toString();
    var credentials = Map.of("email",email,"password",password);
    var registration = call(null,"/auth/register",credentials,200);
    String auth = "Bearer "+registration.required("accessToken").asText();
    call(null,"/auth/login",credentials,200);
    var sessions = call(auth,"/auth/sessions",null,200);
    assertThat(sessions.size()).isEqualTo(2);
    mvc.perform(delete("/api/v1/auth/sessions/"+sessions.get(0).required("id").asText())
        .header("Authorization",auth)).andExpect(status().isOk());
    assertThat(call(auth,"/auth/sessions",null,200).size()).isEqualTo(1);
    String changed = UUID.randomUUID().toString();
    call(auth,"/auth/password",Map.of("currentPassword",password,"newPassword",changed),200);
    assertThat(call(auth,"/auth/sessions",null,200).size()).isZero();
    assertThat(call(null,"/auth/login",Map.of("email",email,"password",changed),200)
        .required("accessToken").asText()).isNotBlank();
  }

  @Test
  @Transactional
  void cancellingPendingPaymentPreservesFundsForDirectTransfer() throws Exception {
    var account = call(null,"/auth/register",Map.of("email",UUID.randomUUID()+"@example.test",
        "password",UUID.randomUUID().toString()),200);
    String auth = "Bearer "+account.required("accessToken").asText();
    String customer = call(auth,"/auth/me",null,200).required("id").asText();
    String source = call(auth,"/wallets?ownerId="+customer,Map.of(),200).required("id").asText();
    UUID other = user();
    var recipient = wallets.create(other,jwt(other)).get("id");
    call(auth,"/wallets/"+source+"/deposits?amount=25",Map.of(),200);
    var body = Map.of("sourceWallet",source,"destinationWallet",recipient,"amount",10);
    String path = "/payments/"+call(auth,"/payments",body,202).required("id").asText();
    call(auth,path+"/cancel",Map.of(),200);
    assertThat(call(auth,path,null,200).required("status").asText()).isEqualTo("CANCELLED");
    assertThat(call(auth,"/wallets/"+source,null,200).required("balance").decimalValue()).isEqualByComparingTo("25");
    call(auth,"/wallets/transfers",body,200);
    assertThat(call(auth,"/wallets/"+source,null,200).required("balance").decimalValue()).isEqualByComparingTo("15");
  }

  @Test void swaggerDocumentsAsyncSubmissionAndSignedInRefund() throws Exception {
    var response=mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse();
    JsonNode api=new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsByteArray());
    var paths=api.required("paths");
    var submit=paths.required("/api/v1/payments").required("post");
    assertThat(submit.at("/responses/202/content/application~1json/example/status").asText()).isEqualTo("PENDING");
    assertThat(submit.at("/responses/202/headers/X-Correlation-ID/schema/format").asText()).isEqualTo("uuid");
    assertThat(submit.at("/requestBody/content/application~1json/example/amount").asDouble()).isPositive();
    assertThat(submit.at("/responses/400/content/application~1json/schema/$ref").asText()).endsWith("LocalError");
    var refund=paths.required("/api/v1/payments/{id}/refund").required("post");
    assertThat(refund.at("/security/0").has("accessToken")).isTrue();
    assertThat(refund.required("description").asText()).contains("Idempotency-Key");
    assertThat(paths.required("/api/v1/auth/login").required("post").path("security").isEmpty()).isTrue();
    assertThat(paths.required("/api/v1/admin/accounts").required("get").required("description").asText())
        .contains("Administrator");
  }
}
