package com.rutvik.payment.local;

 import java.util.*;
 import org.junit.jupiter.api.Test;
 import org.springframework.jdbc.core.JdbcTemplate;
 import org.springframework.test.web.servlet.setup.MockMvcBuilders;
 import org.springframework.web.server.ResponseStatusException;
 
 import static org.assertj.core.api.Assertions.*;
 import static org.mockito.Mockito.*;
 import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
 import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
 
 class AuthenticationTest {
   private final JdbcTemplate db = mock(JdbcTemplate.class);
   private final SecurityConfiguration config = new SecurityConfiguration();
   private final javax.crypto.SecretKey key = config.jwtKey(UUID.randomUUID().toString());
   private final AuthService auth = new AuthService(db, config.passwordEncoder(), config.jwtEncoder(key));
 
   @Test void registrationIssuesVerifiableCustomerToken() {
     var tokens = auth.register(new AuthController.Register("Test@example.test", UUID.randomUUID().toString()));
     var jwt = config.jwtDecoder(key).decode(tokens.accessToken());
     assertThat(jwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
     assertThat(jwt.getClaimAsString("email")).isEqualTo("test@example.test");
     assertThat(auth.me(jwt).id()).isEqualTo(UUID.fromString(jwt.getSubject()));
     assertThat(tokens.refreshToken()).isNotBlank().isNotEqualTo(tokens.accessToken());
   }
 
   @Test void invalidRegistrationDoesNotTouchStorage() throws Exception {
     var mvc = MockMvcBuilders.standaloneSetup(new AuthController(auth)).setControllerAdvice(new ApiErrors()).build();
     mvc.perform(post("/api/v1/auth/register").contentType("application/json").content("{}"))
         .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Validation failed"));
     verifyNoInteractions(db);
   }
 
   @Test void missingAccountAndUnknownSessionAreUnauthorized() {
     assertThatThrownBy(() -> auth.login(new AuthController.Login("missing@example.test","invalid")))
         .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(401));
     assertThatThrownBy(() -> auth.refresh(new AuthController.Refresh(UUID.randomUUID().toString())))
         .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(401));
   }
 }
 