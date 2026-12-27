package com.rutvik.payment.wallet.service;
import com.rutvik.payment.wallet.dto.TransferRequest;
import com.rutvik.payment.wallet.entity.*;
import com.rutvik.payment.wallet.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.util.UUID;
import java.time.*;
import org.springframework.data.domain.*;
@Service
public class WalletService {
  private static final BigDecimal DAILY_LIMIT=new BigDecimal("10000.00");
  private final WalletRepository wallets; private final TransferRepository transfers; private final LedgerEntryRepository ledger; private final OutboxRepository outbox; private final DepositRepository deposits;
  public WalletService(WalletRepository wallets,TransferRepository transfers,LedgerEntryRepository ledger,OutboxRepository outbox,DepositRepository deposits){this.wallets=wallets;this.transfers=transfers;this.ledger=ledger;this.outbox=outbox;this.deposits=deposits;}
  @Transactional public Wallet create(UUID owner){return wallets.findByOwnerId(owner).orElseGet(()->wallets.save(new Wallet(owner)));}
  @Transactional(readOnly=true) public Wallet get(UUID id){return wallets.findById(id).orElseThrow(()->new IllegalArgumentException("Wallet not found"));}
  @Transactional(isolation=Isolation.READ_COMMITTED)
  public Transfer transfer(String key,TransferRequest request){
    if(key==null||key.isBlank()) throw new IllegalArgumentException("Idempotency-Key required");
    if(request.sourceWallet().equals(request.destinationWallet())) throw new IllegalArgumentException("Wallets must differ");
    BigDecimal amount=request.amount();
    if(amount==null||amount.signum()<=0||amount.scale()>2) throw new IllegalArgumentException("Invalid amount");
    var existing=transfers.findByIdempotencyKey(key);
    if(existing.isPresent()){
      Transfer result=existing.get();
      if(!result.getSourceWallet().equals(request.sourceWallet())||!result.getDestinationWallet().equals(request.destinationWallet())||result.getAmount().compareTo(amount)!=0) throw new IllegalArgumentException("Idempotency key reused with different request");
      return result;
    }
    UUID first=request.sourceWallet().compareTo(request.destinationWallet())<0?request.sourceWallet():request.destinationWallet();
    UUID second=first.equals(request.sourceWallet())?request.destinationWallet():request.sourceWallet();
    Wallet one=wallets.lockById(first).orElseThrow(()->new IllegalArgumentException("Wallet not found"));
    Wallet two=wallets.lockById(second).orElseThrow(()->new IllegalArgumentException("Wallet not found"));
    Wallet source=one.getId().equals(request.sourceWallet())?one:two;
    Wallet destination=one.getId().equals(request.destinationWallet())?one:two;
    // Check again while holding row locks; a concurrent identical request may have completed.
    existing=transfers.findByIdempotencyKey(key);
    if(existing.isPresent()){
      Transfer result=existing.get();
      if(!result.getSourceWallet().equals(request.sourceWallet())||!result.getDestinationWallet().equals(request.destinationWallet())||result.getAmount().compareTo(amount)!=0) throw new IllegalArgumentException("Idempotency key reused with different request");
      return result;
    }
    Instant midnight=LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
    BigDecimal spent=transfers.spentSince(source.getId(),midnight);
    if(spent==null)spent=BigDecimal.ZERO;
    if(spent.add(amount).compareTo(DAILY_LIMIT)>0)throw new IllegalStateException("Daily transfer limit exceeded");
    source.debit(amount); destination.credit(amount);
    Transfer result=transfers.saveAndFlush(new Transfer(key,source.getId(),destination.getId(),amount));
    ledger.save(new LedgerEntry(result.getId(),source.getId().toString(),amount.negate()));
    ledger.save(new LedgerEntry(result.getId(),destination.getId().toString(),amount));
    outbox.save(new OutboxEvent("wallet.transfer.completed",result.getId().toString(),"{\"transferId\":\""+result.getId()+"\"}"));
    return result;
  }
  @Transactional(isolation=Isolation.READ_COMMITTED) public Deposit deposit(String key,UUID id,BigDecimal amount){
    if(key==null||key.isBlank()) throw new IllegalArgumentException("Idempotency-Key required");
    if(amount==null||amount.signum()<=0||amount.scale()>2) throw new IllegalArgumentException("Invalid amount");
    var existing=deposits.findByIdempotencyKey(key);
    if(existing.isPresent()) return sameDeposit(existing.get(),id,amount);
    Wallet wallet=wallets.lockById(id).orElseThrow(()->new IllegalArgumentException("Wallet not found"));
    existing=deposits.findByIdempotencyKey(key);
    if(existing.isPresent()) return sameDeposit(existing.get(),id,amount);
    wallet.credit(amount);
    Deposit deposit=deposits.saveAndFlush(new Deposit(key,id,amount));
    ledger.save(new LedgerEntry(deposit.getId(),id.toString(),amount));
    ledger.save(new LedgerEntry(deposit.getId(),"SYSTEM_CLEARING",amount.negate()));
    outbox.save(new OutboxEvent("wallet.deposit.completed",deposit.getId().toString(),"{\"depositId\":\""+deposit.getId()+"\"}"));
    return deposit;
  }
  private Deposit sameDeposit(Deposit deposit,UUID id,BigDecimal amount){
    if(!deposit.getWalletId().equals(id)||deposit.getAmount().compareTo(amount)!=0) throw new IllegalArgumentException("Idempotency key reused with different request");
    return deposit;
  }
  @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public boolean isReconciled(UUID walletId){
    Wallet wallet=get(walletId);
    return ledger.balanceFor(walletId.toString()).compareTo(wallet.getBalance())==0;
  }
  @Transactional(readOnly=true) public Page<LedgerEntry> ledger(UUID walletId,int page,int size){
    get(walletId);
    if(page<0||size<1||size>100||(long)page*size>Integer.MAX_VALUE)throw new IllegalArgumentException("Invalid pagination");
    return ledger.findByAccountId(walletId.toString(),PageRequest.of(page,size,Sort.by("id")));
  }
}
