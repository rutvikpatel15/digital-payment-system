package com.rutvik.payment.ledger.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="reconciliation_runs") public class ReconciliationRun {
  @Id private UUID id;
  @Column(name="wallet_id",nullable=false) private UUID walletId;
  @Column(nullable=false) private boolean reconciled;
  @Column(name="checked_at",nullable=false) private Instant checkedAt;
  protected ReconciliationRun(){}
  public ReconciliationRun(UUID walletId,boolean reconciled){id=UUID.randomUUID();this.walletId=walletId;this.reconciled=reconciled;checkedAt=Instant.now();}
  public UUID getId(){return id;} public UUID getWalletId(){return walletId;} public boolean isReconciled(){return reconciled;} public Instant getCheckedAt(){return checkedAt;}
}
