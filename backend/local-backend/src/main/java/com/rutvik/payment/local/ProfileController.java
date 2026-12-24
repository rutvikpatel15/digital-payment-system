package com.rutvik.payment.local;

import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/users")
public class ProfileController {
  public record ProfileUpdate(String displayName,String phone) {}
   private final ProfileService service;

   public ProfileController(ProfileService service) {
     this.service = service;
   }

   @GetMapping("/{id}")
   public Map<String,Object> get(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.get(id, jwt);
   }

   @PutMapping("/{id}")
   public Map<String,Object> update(@PathVariable UUID id,@RequestBody ProfileUpdate request,@AuthenticationPrincipal Jwt jwt) {
     return service.update(id, request, jwt);
   }

   @GetMapping("/{id}/notifications")
   public List<Map<String,Object>> notifications(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.notifications(id, jwt);
   }
 }
