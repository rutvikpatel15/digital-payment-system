package com.rutvik.payment.payment.service;

import com.rutvik.payment.payment.dto.PaymentRequest;
import com.rutvik.payment.payment.entity.Payment;
import com.rutvik.payment.payment.repository.PaymentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;
import java.time.Duration;
import java.util.UUID;

@Service public class PaymentService {
  private final PaymentRepository payments;private final RestClient wallet;
  public record TransferBody(UUID sourceWallet,UUID destinationWallet,java.math.BigDecimal amount){}
  public record TransferView(UUID id){}
  public PaymentService(PaymentRepository payments,@Value("${WALLET_URL:http://localhost:8083}") String walletUrl){
    this.payments=payments;
    SimpleClientHttpRequestFactory factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(Duration.ofSeconds(3));factory.setReadTimeout(Duration.ofSeconds(5));
    this.wallet=RestClient.builder().baseUrl(walletUrl).requestFactory(factory).build();
  }
  public Payment pay(String key,PaymentRequest request){
    if(key==null||key.isBlank())throw new IllegalArgumentException("Idempotency-Key required");
    if(request.sourceWallet().equals(request.destinationWallet()))throw new IllegalArgumentException("Wallets must differ");
    var existing=payments.findByIdempotencyKey(key);
    if(existing.isPresent())return samePayment(existing.get(),request);
    Payment payment;
    try {
      payment=payments.saveAndFlush(new Payment(key,request.sourceWallet(),request.destinationWallet(),request.amount()));
    } catch(DataIntegrityViolationException duplicate){
      return payments.findByIdempotencyKey(key).map(found->samePayment(found,request)).orElseThrow(()->duplicate);
    }
    try {
      TransferView transfer=wallet.post().uri("/api/v1/wallets/transfers").header("Idempotency-Key","payment-"+payment.getId()).body(new TransferBody(request.sourceWallet(),request.destinationWallet(),request.amount())).retrieve().body(TransferView.class);
      if(transfer==null || transfer.id()==null)throw new IllegalStateException("Wallet did not return transfer receipt");
      payment.complete(transfer.id());return payments.saveAndFlush(payment);
    } catch(HttpClientErrorException rejected){
      payment.fail();
      payments.save(payment);
      throw rejected;
    } catch(RuntimeException uncertain){
      // A timeout or server error can occur after the wallet committed the transfer.
      payment.requireReconciliation();
      payments.save(payment);
      throw uncertain;
    }
  }
  private Payment samePayment(Payment payment,PaymentRequest request){
    if(!payment.getSourceWallet().equals(request.sourceWallet())||!payment.getDestinationWallet().equals(request.destinationWallet())||payment.getAmount().compareTo(request.amount())!=0)throw new IllegalArgumentException("Idempotency key reused with different request");
    return payment;
  }
  @Transactional public Payment refund(UUID id){
    Payment payment=payments.lockById(id).orElseThrow(()->new IllegalArgumentException("Payment not found"));
    if(payment.getStatus().equals("REFUNDED"))return payment;
    if(!payment.getStatus().equals("COMPLETED"))throw new IllegalStateException("Payment not refundable");
    TransferView reverse=wallet.post().uri("/api/v1/wallets/transfers").header("Idempotency-Key","refund-"+id).body(new TransferBody(payment.getDestinationWallet(),payment.getSourceWallet(),payment.getAmount())).retrieve().body(TransferView.class);
    if(reverse==null || reverse.id()==null)throw new IllegalStateException("Wallet did not return refund receipt");
    payment.refunded(reverse.id());return payment;
  }
  @Transactional(readOnly=true) public Payment get(UUID id){return payments.findById(id).orElseThrow(()->new IllegalArgumentException("Payment not found"));}
  @Transactional(readOnly=true) public Page<Payment> history(UUID walletId,int page,int size){if(page<0||size<1||size>100)throw new IllegalArgumentException("Invalid pagination");return payments.findBySourceWallet(walletId,PageRequest.of(page,size,Sort.by("createdAt").descending()));}
}
