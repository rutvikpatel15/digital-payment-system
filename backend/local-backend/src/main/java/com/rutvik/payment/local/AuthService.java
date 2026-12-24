package com.rutvik.payment.local;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.rutvik.payment.local.AuthController.*;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

  private final JdbcTemplate db;
  private final PasswordEncoder passwords;
  private final JwtEncoder encoder;
  private final SecureRandom random=new SecureRandom();
  public AuthService(JdbcTemplate db,PasswordEncoder passwords,JwtEncoder encoder) {
    this.db=db;this.passwords=passwords;this.encoder=encoder;
  }
  @Transactional
  public Tokens register(Register request) {
    UUID id=UUID.randomUUID();
    try {
      db.update("INSERT INTO auth_schema.accounts(id,email,password_hash,role) VALUES(?,?,?,'CUSTOMER')",
        id,request.email().trim().toLowerCase(Locale.ROOT),passwords.encode(request.password()));
      db.update("INSERT INTO user_schema.user_profiles(id,display_name) VALUES(?,?)",id,request.email().split("@")[0]);
    } catch(DuplicateKeyException e) { throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered"); }
    return issue(id,request.email().trim().toLowerCase(Locale.ROOT),"CUSTOMER");
  }
  @Transactional
  public Tokens login(Login request) {
    List<Map<String,Object>> rows=db.queryForList("SELECT id,email,password_hash,role FROM auth_schema.accounts WHERE email=?",
      request.email().trim().toLowerCase(Locale.ROOT));
    if(rows.isEmpty()||!passwords.matches(request.password(),(String)rows.getFirst().get("password_hash")))
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials");
    Map<String,Object> row=rows.getFirst();
    return issue((UUID)row.get("id"),(String)row.get("email"),(String)row.get("role"));
  }
  @Transactional
  public Tokens refresh(Refresh request) {
    String hashed=hash(request.refreshToken());
    List<Map<String,Object>> rows=db.queryForList(
      "SELECT account_id FROM auth_schema.refresh_sessions WHERE token_hash=? AND revoked=false AND expires_at>now() FOR UPDATE",hashed);
    if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid refresh token");
    db.update("UPDATE auth_schema.refresh_sessions SET revoked=true WHERE token_hash=?",hashed);
    UUID id=(UUID)rows.getFirst().get("account_id");
    Map<String,Object> account=db.queryForMap("SELECT email,role FROM auth_schema.accounts WHERE id=?",id);
    return issue(id,(String)account.get("email"),(String)account.get("role"));
  }
  @Transactional
  public void logout(Refresh request) {
    db.update("UPDATE auth_schema.refresh_sessions SET revoked=true WHERE token_hash=?",hash(request.refreshToken()));
  }
  public UserView me(Jwt jwt) {
    return new UserView(UUID.fromString(jwt.getSubject()),jwt.getClaimAsString("email"),jwt.getClaimAsString("role"));
  }

  @Transactional
  public void changePassword(Jwt jwt,Change change) {
     UUID user=UUID.fromString(jwt.getSubject());
     String hash=db.queryForObject("SELECT password_hash FROM auth_schema.accounts WHERE id=? FOR UPDATE",String.class,user);
     if(!passwords.matches(change.currentPassword(),hash))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
     db.update("UPDATE auth_schema.accounts SET password_hash=? WHERE id=?",passwords.encode(change.newPassword()),user);
     db.update("UPDATE auth_schema.refresh_sessions SET revoked=true WHERE account_id=?",user);
   }
  public List<Map<String,Object>> sessions(Jwt jwt) {
     return db.queryForList("SELECT id,expires_at FROM auth_schema.refresh_sessions WHERE account_id=? AND NOT revoked AND expires_at>now()",UUID.fromString(jwt.getSubject()));
   }
  public void revoke(Jwt jwt,UUID id) {
     db.update("UPDATE auth_schema.refresh_sessions SET revoked=true WHERE account_id=? AND id=?",UUID.fromString(jwt.getSubject()),id);
   }
   private Tokens issue(UUID id,String email,String role) {
    Instant now=Instant.now();
    JwtClaimsSet claims=JwtClaimsSet.builder().issuer("digital-payment-system-local").subject(id.toString()).issuedAt(now)
      .expiresAt(now.plusSeconds(900)).claim("email",email).claim("role",role).build();
    String access=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue();
    byte[] secret=new byte[32];random.nextBytes(secret);
    String refresh=Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    db.update("INSERT INTO auth_schema.refresh_sessions(id,account_id,token_hash,expires_at) VALUES(?,?,?,?)",
      UUID.randomUUID(),id,hash(refresh),java.sql.Timestamp.from(now.plus(Duration.ofDays(7))));
    return new Tokens(access,refresh,"Bearer",900);
  }
  private String hash(String token) {
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
    catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
}
