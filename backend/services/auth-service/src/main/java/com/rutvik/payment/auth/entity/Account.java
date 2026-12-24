package com.rutvik.payment.auth.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="accounts") public class Account {
  @Id private UUID id;
  @Column(nullable=false,unique=true,length=254) private String email;
  @Column(name="password_hash",nullable=false) private String passwordHash;
  @Column(nullable=false,length=32) private String role;
  @Column(name="created_at",nullable=false) private Instant createdAt;
  protected Account(){}
  public Account(String email,String passwordHash,String role){this.id=UUID.randomUUID();this.email=email;this.passwordHash=passwordHash;this.role=role;this.createdAt=Instant.now();}
  public UUID getId(){return id;} public String getEmail(){return email;} public String getPasswordHash(){return passwordHash;} public String getRole(){return role;}
}
