package com.rutvik.payment.wallet.entity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;
@Entity @Table(name="wallets", indexes=@Index(name="idx_wallet_owner", columnList="owner_id", unique=true))
public class Wallet {
  @Id private UUID id;
  @Column(name="owner_id",nullable=false,unique=true) private UUID ownerId;
  @Column(nullable=false,precision=19,scale=2) private BigDecimal balance;
  @Version private long version;
  protected Wallet() {}
  public Wallet(UUID ownerId) { this.id=UUID.randomUUID(); this.ownerId=ownerId; this.balance=BigDecimal.ZERO.setScale(2); }
  public UUID getId(){return id;} public UUID getOwnerId(){return ownerId;} public BigDecimal getBalance(){return balance;}
  public void credit(BigDecimal amount){balance=balance.add(amount);}
  public void debit(BigDecimal amount){if(balance.compareTo(amount)<0) throw new IllegalStateException("Insufficient balance"); balance=balance.subtract(amount);}
}
