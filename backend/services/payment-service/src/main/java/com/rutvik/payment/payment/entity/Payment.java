package com.rutvik.payment.payment.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="payments") public class Payment {
  @Id private UUID id;
  @Column(name="idempotency_key",nullable=false,unique=true) private String idempotencyKey;
  @Column(name="source_wallet",nullable=false) private UUID sourceWallet;
  @Column(name="destination_wallet",nullable=false) private UUID destinationWallet;
  @Column(nullable=false,precision=19,scale=2) private BigDecimal amount;
  @Column(nullable=false,length=32) private String status;
  @Column(name="transfer_id") private UUID transferId;
  @Column(name="refund_transfer_id") private UUID refundTransferId;
  @Column(name="created_at",nullable=false) private Instant createdAt;
  @Version private long version;
  protected Payment(){}
  public Payment(String key,UUID source,UUID destination,BigDecimal amount){id=UUID.randomUUID();idempotencyKey=key;sourceWallet=source;destinationWallet=destination;this.amount=amount;status="PENDING";createdAt=Instant.now();}
  public UUID getId(){return id;} public UUID getSourceWallet(){return sourceWallet;} public UUID getDestinationWallet(){return destinationWallet;} public BigDecimal getAmount(){return amount;} public String getStatus(){return status;} public UUID getTransferId(){return transferId;} public UUID getRefundTransferId(){return refundTransferId;}
  public void complete(UUID transferId){this.transferId=transferId;status="COMPLETED";}
  public void fail(){status="FAILED";}
  public void requireReconciliation(){status="RECONCILIATION_REQUIRED";}
  public void refunded(UUID transferId){this.refundTransferId=transferId;status="REFUNDED";}
}
