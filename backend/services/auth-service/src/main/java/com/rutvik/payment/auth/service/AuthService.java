package com.rutvik.payment.auth.service;
import com.rutvik.payment.auth.dto.AuthDtos.*;
import com.rutvik.payment.auth.entity.*;
import com.rutvik.payment.auth.repository.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
@Service public class AuthService {
  private final AccountRepository accounts;private final RefreshSessionRepository sessions;private final PasswordEncoder passwords;private final JwtEncoder encoder;private final SecureRandom random=new SecureRandom();
  public AuthService(AccountRepository accounts,RefreshSessionRepository sessions,PasswordEncoder passwords,JwtEncoder encoder){this.accounts=accounts;this.sessions=sessions;this.passwords=passwords;this.encoder=encoder;}
  @Transactional public Tokens register(Register request){
    String email=request.email().trim().toLowerCase(Locale.ROOT);
    if(accounts.findByEmail(email).isPresent())throw new IllegalArgumentException("Email already registered");
    Account account=accounts.saveAndFlush(new Account(email,passwords.encode(request.password()),"CUSTOMER"));
    return issue(account);
  }
  @Transactional public Tokens login(Login request){
    Account account=accounts.findByEmail(request.email().trim().toLowerCase(Locale.ROOT)).orElseThrow(()->new IllegalArgumentException("Invalid credentials"));
    if(!passwords.matches(request.password(),account.getPasswordHash()))throw new IllegalArgumentException("Invalid credentials");
    return issue(account);
  }
  @Transactional public Tokens refresh(Refresh request){
    RefreshSession session=sessions.findByTokenHash(hash(request.refreshToken())).orElseThrow(()->new IllegalArgumentException("Invalid refresh token"));
    if(!session.isUsable())throw new IllegalArgumentException("Refresh token expired or revoked");
    session.revoke();
    Account account=accounts.findById(session.getAccountId()).orElseThrow(()->new IllegalArgumentException("Account not found"));
    return issue(account);
  }
  @Transactional public void logout(Refresh request){sessions.findByTokenHash(hash(request.refreshToken())).ifPresent(RefreshSession::revoke);}
  private Tokens issue(Account account){
    Instant now=Instant.now();
    JwtClaimsSet claims=JwtClaimsSet.builder().issuer("portfolio-auth").subject(account.getId().toString()).issuedAt(now).expiresAt(now.plusSeconds(900)).claim("email",account.getEmail()).claim("role",account.getRole()).build();
    String access=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue();
    byte[] secret=new byte[32];random.nextBytes(secret);String refresh=Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    sessions.save(new RefreshSession(account.getId(),hash(refresh),now.plus(Duration.ofDays(7))));
    return new Tokens(access,refresh,"Bearer",900);
  }
  private String hash(String value){
    try {byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));return HexFormat.of().formatHex(bytes);}
    catch(NoSuchAlgorithmException e){throw new IllegalStateException("SHA-256 unavailable",e);}
  }
}
