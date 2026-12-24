package com.rutvik.payment.auth.controller;
import com.rutvik.payment.auth.dto.AuthDtos.*;
import com.rutvik.payment.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequestMapping("/api/v1/auth") public class AuthController {
  private final AuthService service;
  public AuthController(AuthService service){this.service=service;}
  @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED) public Tokens register(@Valid @RequestBody Register request){return service.register(request);}
  @PostMapping("/login") public Tokens login(@Valid @RequestBody Login request){return service.login(request);}
  @PostMapping("/refresh") public Tokens refresh(@Valid @RequestBody Refresh request){return service.refresh(request);}
  @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT) public void logout(@Valid @RequestBody Refresh request){service.logout(request);}
  @GetMapping("/me") public Map<String,Object> me(JwtAuthenticationToken token){return Map.of("id",token.getName(),"email",token.getToken().getClaimAsString("email"),"role",token.getToken().getClaimAsString("role"));}
}
