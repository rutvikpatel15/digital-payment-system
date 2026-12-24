package com.rutvik.payment.wallet;

import com.rutvik.payment.wallet.dto.TransferRequest;
import com.rutvik.payment.wallet.entity.Wallet;
import com.rutvik.payment.wallet.repository.TransferRepository;
import com.rutvik.payment.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties="outbox.poll-delay-ms=3600000")
@Testcontainers(disabledWithoutDocker=true)
class ConcurrentTransferIntegrationTest {
  @Container static PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17-alpine");
  @DynamicPropertySource static void database(DynamicPropertyRegistry registry){
    registry.add("spring.datasource.url",postgres::getJdbcUrl);
    registry.add("spring.datasource.username",postgres::getUsername);
    registry.add("spring.datasource.password",postgres::getPassword);
  }
  @Autowired WalletService wallets;
  @Autowired TransferRepository transfers;

  @Test void concurrentTransfersCannotOverspend() throws Exception {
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
      assertEquals(10,transfers.count());
      assertTrue(wallets.isReconciled(source.getId()));
      assertTrue(wallets.isReconciled(destination.getId()));
    } finally {workers.shutdownNow();}
  }
}
