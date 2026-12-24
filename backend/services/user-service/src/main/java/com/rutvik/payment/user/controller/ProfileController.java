package com.rutvik.payment.user.controller;
import com.rutvik.payment.user.dto.ProfileRequest;
import com.rutvik.payment.user.entity.UserProfile;
import com.rutvik.payment.user.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController @RequestMapping("/api/v1/users") public class ProfileController {
  private final ProfileService service;
  public ProfileController(ProfileService service){this.service=service;}
  @GetMapping("/{id}") public UserProfile get(@PathVariable UUID id){return service.get(id);}
  @PutMapping("/{id}") public UserProfile upsert(@PathVariable UUID id,@Valid @RequestBody ProfileRequest request){return service.upsert(id,request);}
}
