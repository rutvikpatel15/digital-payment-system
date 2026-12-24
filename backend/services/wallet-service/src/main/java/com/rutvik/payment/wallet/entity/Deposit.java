package com.rutvik.payment.wallet.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="deposits")
public class Deposit {
  @Id private UUID id;
  @Column(name="idempotency_key",nullable=false,unique=true) private String idempotencyKey;
  @Column(name="wallet_id",nullable=false) private UUID walletId;
  @Column(nullable=false,precision=19,scale=2) private BigDecimal amount;
  @Column(name="created_at",nullable=false) private Instant createdAt;
  protected Deposit() {}
  public Deposit(String key, UUID walletId, BigDecimal amount) {
    this.id=UUID.randomUUID();this.idempotencyKey=key;this.walletId=walletId;this.amount=amount;this.createdAt=Instant.now();
  }
  public UUID getId(){return id;}
  public UUID getWalletId(){return walletId;}
  public BigDecimal getAmount(){return amount;}
  public Instant getCreatedAt(){return createdAt;}
}
