package com.rutvik.payment.ledger.service;

import com.rutvik.payment.ledger.entity.ReconciliationRun;
import com.rutvik.payment.ledger.repository.ReconciliationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import java.time.Duration;
import java.util.*;

@Service public class LedgerService {
  private final ReconciliationRepository runs;private final RestClient wallet;
  public record ReconciliationResult(boolean reconciled){}
  public LedgerService(ReconciliationRepository runs,@Value("${WALLET_URL:http://localhost:8083}") String walletUrl){
    this.runs=runs;SimpleClientHttpRequestFactory factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(Duration.ofSeconds(3));factory.setReadTimeout(Duration.ofSeconds(5));
    wallet=RestClient.builder().baseUrl(walletUrl).requestFactory(factory).build();
  }
  public ReconciliationRun reconcile(UUID walletId){
    ReconciliationResult result=wallet.get().uri("/api/v1/wallets/{id}/reconciliation",walletId).retrieve().body(ReconciliationResult.class);
    if(result==null)throw new IllegalStateException("Wallet reconciliation unavailable");
    return runs.save(new ReconciliationRun(walletId,result.reconciled()));
  }
  public Page<ReconciliationRun> history(UUID walletId,int page){if(page<0)throw new IllegalArgumentException("Invalid page");return runs.findByWalletId(walletId,PageRequest.of(page,20,Sort.by("checkedAt").descending()));}
}
