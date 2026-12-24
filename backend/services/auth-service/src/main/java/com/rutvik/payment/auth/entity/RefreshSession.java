package com.rutvik.payment.auth.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="refresh_sessions") public class RefreshSession {
  @Id private UUID id;
  @Column(name="account_id",nullable=false) private UUID accountId;
  @Column(name="token_hash",nullable=false,unique=true,length=64) private String tokenHash;
  @Column(name="expires_at",nullable=false) private Instant expiresAt;
  @Column(nullable=false) private boolean revoked;
  protected RefreshSession(){}
  public RefreshSession(UUID accountId,String tokenHash,Instant expiresAt){id=UUID.randomUUID();this.accountId=accountId;this.tokenHash=tokenHash;this.expiresAt=expiresAt;}
  public UUID getAccountId(){return accountId;} public boolean isUsable(){return !revoked && expiresAt.isAfter(Instant.now());} public void revoke(){revoked=true;}
}
