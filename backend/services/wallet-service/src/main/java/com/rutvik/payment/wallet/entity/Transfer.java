package com.rutvik.payment.wallet.entity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="transfers",uniqueConstraints=@UniqueConstraint(name="uq_transfer_key",columnNames="idempotency_key"))
public class Transfer {
  @Id private UUID id;
  @Column(name="idempotency_key",nullable=false,unique=true) private String idempotencyKey;
  @Column(name="source_wallet",nullable=false) private UUID sourceWallet;
  @Column(name="destination_wallet",nullable=false) private UUID destinationWallet;
  @Column(nullable=false,precision=19,scale=2) private BigDecimal amount;
  @Column(nullable=false) private Instant createdAt;
  protected Transfer(){}
  public Transfer(String key,UUID source,UUID destination,BigDecimal amount){this.id=UUID.randomUUID();this.idempotencyKey=key;this.sourceWallet=source;this.destinationWallet=destination;this.amount=amount;this.createdAt=Instant.now();}
  public UUID getId(){return id;} public String getIdempotencyKey(){return idempotencyKey;} public UUID getSourceWallet(){return sourceWallet;} public UUID getDestinationWallet(){return destinationWallet;} public BigDecimal getAmount(){return amount;} public Instant getCreatedAt(){return createdAt;}
}
