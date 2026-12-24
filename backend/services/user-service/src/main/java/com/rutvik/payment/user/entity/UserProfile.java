package com.rutvik.payment.user.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="user_profiles") public class UserProfile {
  @Id private UUID id;
  @Column(name="display_name",nullable=false,length=120) private String displayName;
  @Column(length=30) private String phone;
  @Column(name="updated_at",nullable=false) private Instant updatedAt;
  @Version private long version;
  protected UserProfile(){}
  public UserProfile(UUID id,String name,String phone){this.id=id;update(name,phone);}
  public UUID getId(){return id;} public String getDisplayName(){return displayName;} public String getPhone(){return phone;} public Instant getUpdatedAt(){return updatedAt;}
  public void update(String name,String phone){this.displayName=name.trim();this.phone=phone==null?null:phone.trim();this.updatedAt=Instant.now();}
}
