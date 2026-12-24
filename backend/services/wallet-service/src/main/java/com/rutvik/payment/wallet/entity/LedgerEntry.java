package com.rutvik.payment.wallet.entity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;
@Entity @Table(name="ledger_entries",indexes=@Index(name="idx_ledger_operation",columnList="operation_id"))
public class LedgerEntry {
  @Id private UUID id;
  @Column(name="operation_id",nullable=false) private UUID operationId;
  @Column(name="account_id",nullable=false) private String accountId;
  @Column(nullable=false,precision=19,scale=2) private BigDecimal amount;
  protected LedgerEntry(){}
  public LedgerEntry(UUID operationId,String accountId,BigDecimal amount){this.id=UUID.randomUUID();this.operationId=operationId;this.accountId=accountId;this.amount=amount;}
  public UUID getOperationId(){return operationId;}
  public String getAccountId(){return accountId;}
  public BigDecimal getAmount(){return amount;}
}
