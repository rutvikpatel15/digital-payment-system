package com.rutvik.payment.wallet;

import com.rutvik.payment.wallet.dto.TransferRequest;
import com.rutvik.payment.wallet.entity.Wallet;
import com.rutvik.payment.wallet.repository.TransferRepository;
import com.rutvik.payment.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.DockerClientFactory;
import org.junit.jupiter.api.condition.EnabledIf;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties="outbox.poll-delay-ms=3600000")
@AutoConfigureMockMvc
@EnabledIf("databaseAvailable")
class ConcurrentTransferIntegrationTest {
  private static final String PORT = System.getenv("PAYMENT_FIXTURE_PORT");
  private static PostgreSQLContainer<?> postgres;

  static boolean databaseAvailable() {
    return PORT != null || DockerClientFactory.instance().isDockerAvailable();
  }

  @DynamicPropertySource static void database(DynamicPropertyRegistry registry){
    if (PORT != null) {
      int port = Integer.parseInt(PORT);
      if (port < 1024 || port > 65535 || port == 5435) throw new IllegalArgumentException("Unsafe fixture port");
      registry.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + port + "/wallet_fixture");
      registry.add("spring.datasource.username", () -> Objects.requireNonNull(System.getenv("TEST_DB_USERNAME")));
      registry.add("spring.datasource.password", () -> Objects.requireNonNull(System.getenv("TEST_DB_PASSWORD")));
      return;
    }
    postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    postgres.start();
    registry.add("spring.datasource.url",postgres::getJdbcUrl);
    registry.add("spring.datasource.username",postgres::getUsername);
    registry.add("spring.datasource.password",postgres::getPassword);
  }
  @org.junit.jupiter.api.AfterAll static void stopContainer() {
    if (postgres != null) postgres.stop();
  }
  @Autowired WalletService wallets;
  @Autowired TransferRepository transfers;
  @Autowired MockMvc mvc;

  @Test void concurrentReplaysReturnOneTransferAndHttpRejectsChangedIntent() throws Exception {
    UUID owner = UUID.randomUUID();
    UUID from = wallets.create(owner).getId();
    UUID to = wallets.create(UUID.randomUUID()).getId();
    String base = "/api/v1/wallets";
    String key = UUID.randomUUID().toString();
    mvc.perform(post(base).param("ownerId",owner.toString()))
        .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(from.toString()));
    for (int n=0;n<2;n++) {
      mvc.perform(post(base+"/{id}/deposits",from).header("Idempotency-Key","seed-"+key).param("amount","4.00"))
          .andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(4.0));
    }
    var barrier = new CyclicBarrier(8);
    var request = new TransferRequest(from,to,BigDecimal.ONE);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var ids = new ArrayList<Future<UUID>>();
      for (int i=0;i<8;i++) ids.add(executor.submit(() -> {
        barrier.await(10,TimeUnit.SECONDS);
        return wallets.transfer(key,request).getId();
      }));
      UUID posted = ids.getFirst().get(20,TimeUnit.SECONDS);
      for (var result : ids) assertEquals(posted,result.get(20,TimeUnit.SECONDS));
      assertEquals(posted,wallets.transfer(key,request).getId());
    }
    mvc.perform(post(base+"/transfers").header("Idempotency-Key",key).contentType("application/json")
        .content("""
            {"sourceWallet":"%s","destinationWallet":"%s","amount":2}
            """.formatted(from,to)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Idempotency key reused with different request"));
    mvc.perform(get(base+"/{id}",from)).andExpect(jsonPath("$.balance").value(3.0));
    mvc.perform(get(base+"/{id}/ledger",from)).andExpect(jsonPath("$.totalElements").value(2));
    mvc.perform(get(base+"/{id}/reconciliation",from)).andExpect(jsonPath("$.reconciled").value(true));
    assertTrue(wallets.isReconciled(to));
  }

  @Test void bothUuidOrderingsDebitTheActualSender() {
    UUID a = wallets.create(UUID.randomUUID()).getId();
    UUID b = wallets.create(UUID.randomUUID()).getId();
    UUID low = a.compareTo(b) < 0 ? a : b;
    UUID high = low.equals(a) ? b : a;
    wallets.deposit("seed-"+low, low, BigDecimal.TEN);
    wallets.transfer("forward-"+low, new TransferRequest(low, high, new BigDecimal("4.00")));
    assertEquals(0, wallets.get(low).getBalance().compareTo(new BigDecimal("6.00")));
    assertEquals(0, wallets.get(high).getBalance().compareTo(new BigDecimal("4.00")));
    wallets.transfer("reverse-"+high, new TransferRequest(high, low, BigDecimal.ONE));
    assertEquals(0, wallets.get(low).getBalance().compareTo(new BigDecimal("7.00")));
    assertEquals(0, wallets.get(high).getBalance().compareTo(new BigDecimal("3.00")));
    assertTrue(wallets.isReconciled(low));
    assertTrue(wallets.isReconciled(high));
  }

  @Test void concurrentTransfersCannotOverspend() throws Exception {
    long before = transfers.count();
    Wallet source=wallets.create(UUID.randomUUID());
    Wallet destination=wallets.create(UUID.randomUUID());
    wallets.deposit("seed-"+source.getId(),source.getId(),new BigDecimal("10.00"));
    ExecutorService workers=Executors.newFixedThreadPool(12);
    try {
      List<Future<Boolean>> results=new ArrayList<>();
      for(int i=0;i<20;i++){
        String key="concurrent-"+source.getId()+"-"+i;
        results.add(workers.submit(()->{
          try {wallets.transfer(key,new TransferRequest(source.getId(),destination.getId(),new BigDecimal("1.00")));return true;}
          catch(IllegalStateException insufficient){return false;}
        }));
      }
      long successes=0;for(Future<Boolean> result:results)if(result.get(30,TimeUnit.SECONDS))successes++;
      assertEquals(10,successes);
      assertEquals(0,wallets.get(source.getId()).getBalance().compareTo(BigDecimal.ZERO));
      assertEquals(0,wallets.get(destination.getId()).getBalance().compareTo(new BigDecimal("10.00")));
      assertEquals(before+10,transfers.count());
      assertTrue(wallets.isReconciled(source.getId()));
      assertTrue(wallets.isReconciled(destination.getId()));
      var first = wallets.ledger(source.getId(),0,5).getContent();
      var second = wallets.ledger(source.getId(),1,5).getContent();
      assertEquals(5,first.size());
      assertEquals(5,second.size());
      var ids = new HashSet<UUID>();
      first.forEach(entry -> assertTrue(ids.add(entry.getOperationId())));
      second.forEach(entry -> assertTrue(ids.add(entry.getOperationId())));
      assertThrows(IllegalArgumentException.class, () -> wallets.ledger(source.getId(),Integer.MAX_VALUE,100));
    } finally {workers.shutdownNow();}
  }
}
