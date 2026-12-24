package com.rutvik.payment.local;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.rutvik.payment.local.ProfileController.*;
import org.springframework.stereotype.Service;

@Service
public class ProfileService {

  private final com.github.benmanes.caffeine.cache.Cache<UUID,Map<String,Object>> profiles=
       com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(512).expireAfterWrite(java.time.Duration.ofSeconds(30)).build();
   private final JdbcTemplate db;
  public ProfileService(JdbcTemplate db){this.db=db;}
  private void owner(UUID id,Jwt jwt){
    if(!id.toString().equals(jwt.getSubject())&&!"ADMIN".equals(jwt.getClaimAsString("role")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Profile belongs to another user");
  }
  public Map<String,Object> get(UUID id,Jwt jwt) {
    owner(id,jwt);return profiles.get(id,key->db.queryForMap("SELECT * FROM user_schema.user_profiles WHERE id=?",key));
  }
  @Transactional
  public Map<String,Object> update(UUID id,ProfileUpdate request,Jwt jwt) {
    owner(id,jwt);
    if(request.displayName()==null||request.displayName().isBlank()||request.displayName().length()>120)
      throw new IllegalArgumentException("Display name required, at most 120 characters");
    db.update("UPDATE user_schema.user_profiles SET display_name=?,phone=?,updated_at=now(),version=version+1 WHERE id=?",
      request.displayName().trim(),request.phone(),id);
    org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
       new org.springframework.transaction.support.TransactionSynchronization(){
         @Override public void afterCommit(){profiles.invalidate(id);}
       });
     return db.queryForMap("SELECT * FROM user_schema.user_profiles WHERE id=?",id);
  }
  public List<Map<String,Object>> notifications(UUID id,Jwt jwt) {
    owner(id,jwt);
    return db.queryForList("SELECT id,topic,payload,delivered_at FROM notification_schema.notifications WHERE owner_id=? ORDER BY delivered_at DESC LIMIT 100",id);
  }
}
