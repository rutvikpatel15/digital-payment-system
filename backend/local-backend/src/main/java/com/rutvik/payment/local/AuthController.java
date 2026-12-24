package com.rutvik.payment.local;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/auth")
public class AuthController {
  public record Register(@NotBlank @Email String email,@NotBlank @Size(min=8,max=100) String password) {}
  public record Login(@NotBlank String email,@NotBlank String password) {}
  public record Refresh(@NotBlank String refreshToken) {}
  public record Tokens(String accessToken,String refreshToken,String tokenType,long expiresIn) {}
  public record UserView(UUID id,String email,String role) {}
  public record Change(@NotBlank String currentPassword,@NotBlank @Size(min=12,max=72) String newPassword){}
   private final AuthService service;

   public AuthController(AuthService service) {
     this.service = service;
   }

   @PostMapping("/register")
   public Tokens register(@Valid @RequestBody Register request) {
     return service.register(request);
   }

   @PostMapping("/login")
   public Tokens login(@Valid @RequestBody Login request) {
     return service.login(request);
   }

   @PostMapping("/refresh")
   public Tokens refresh(@Valid @RequestBody Refresh request) {
     return service.refresh(request);
   }

   @PostMapping("/logout")
   public void logout(@Valid @RequestBody Refresh request) {
     service.logout(request);
   }

   @GetMapping("/me")
   public UserView me(@AuthenticationPrincipal Jwt jwt) {
     return service.me(jwt);
   }

   @PostMapping("/password")
   public void changePassword(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Change change) {
     service.changePassword(jwt, change);
   }

   @GetMapping("/sessions")
   public List<Map<String,Object>> sessions(@AuthenticationPrincipal Jwt jwt) {
     return service.sessions(jwt);
   }

   @DeleteMapping("/sessions/{id}")
   public void revoke(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id) {
     service.revoke(jwt, id);
   }
 }
