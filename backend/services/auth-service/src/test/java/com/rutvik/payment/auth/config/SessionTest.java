package com.rutvik.payment.auth.config;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import static org.mockito.Mockito.*;
import com.rutvik.payment.auth.controller.AuthController;
import com.rutvik.payment.auth.dto.AuthDtos.*;
import com.rutvik.payment.auth.entity.*;
import com.rutvik.payment.auth.repository.*;
import com.rutvik.payment.auth.service.AuthService;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.jwt.*;
import java.time.Instant;

class SessionTest {
    final SecurityConfig config = new SecurityConfig();
    final AccountRepository accounts = mock(AccountRepository.class);
    final RefreshSessionRepository sessions = mock(RefreshSessionRepository.class);
    final String email = "customer@example.test";
    final String password = "fixture-only-123";
    final javax.crypto.SecretKey key = config.jwtKey("fixture!".repeat(4));
    final AuthController api = new AuthController(new AuthService(accounts, sessions,
            config.passwordEncoder(), config.jwtEncoder(key)));

    @Test void registrationLoginAndSingleUseRotation() {
        when(accounts.saveAndFlush(any())).thenAnswer(call -> {
            Account a = call.getArgument(0);
            when(accounts.findByEmail(email)).thenReturn(Optional.of(a));
            when(accounts.findById(a.getId())).thenReturn(Optional.of(a));
            return a;
        });
        var tokens = api.register(new Register(email.toUpperCase(Locale.ROOT), password));
        var jwt = config.jwtDecoder(key).decode(tokens.accessToken());
        var me = api.me(new JwtAuthenticationToken(jwt));
        assertEquals(email, me.get("email"));
        assertEquals("CUSTOMER", me.get("role"));
        assertEquals(900, tokens.expiresInSeconds());
        assertThrows(IllegalArgumentException.class, () -> api.register(new Register(email, password)));
        assertThrows(IllegalArgumentException.class, () -> api.login(new Login(email, "wrong")));
        var login = api.login(new Login(email, password));
        var session = new RefreshSession(UUID.fromString(jwt.getSubject()), "hash", Instant.now().plusSeconds(600));
        when(sessions.findByTokenHash(anyString())).thenReturn(Optional.of(session));
        var request = new Refresh(login.refreshToken());
        assertNotEquals(login.refreshToken(), api.refresh(request).refreshToken());
        assertThrows(IllegalArgumentException.class, () -> api.refresh(request));
    }

    @Test void expiredUnknownAndLoggedOutSessionsCannotRotate() {
        var request = new Refresh("fixture");
        assertThrows(IllegalArgumentException.class, () -> api.login(new Login(email, password)));
        assertThrows(IllegalArgumentException.class, () -> api.refresh(request));
        var expired = new RefreshSession(UUID.randomUUID(), "old", Instant.EPOCH);
        var active = new RefreshSession(UUID.randomUUID(), "new", Instant.now().plusSeconds(600));
        when(sessions.findByTokenHash(anyString())).thenReturn(Optional.of(expired), Optional.of(active));
        assertThrows(IllegalArgumentException.class, () -> api.refresh(request));
        api.logout(request);
        assertFalse(active.isUsable());
        verify(sessions, never()).save(any());
    }

    @Test void rejectsExpiredSignedAccessAndShortKey() {
        assertThrows(IllegalArgumentException.class, () -> config.jwtKey("short"));
        var claims = JwtClaimsSet.builder().subject("fixture").issuedAt(Instant.EPOCH)
                .expiresAt(Instant.EPOCH.plusSeconds(900)).build();
        var header = JwsHeader.with(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build();
        var token = config.jwtEncoder(key).encode(JwtEncoderParameters.from(header, claims));
        assertThrows(JwtValidationException.class, () -> config.jwtDecoder(key).decode(token.getTokenValue()));
    }

    @Test void optionalSeedValidatesPairAndNeverOverwrites() throws Exception {
        var seed = new AdminSeed();
        var encoder = config.passwordEncoder();
        seed.optionalAdmin(accounts, encoder, "", "").run(null);
        assertThrows(IllegalArgumentException.class, () -> seed.optionalAdmin(accounts, encoder, email, "").run(null));
        assertThrows(IllegalArgumentException.class, () -> seed.optionalAdmin(accounts, encoder, "", password).run(null));
        verifyNoInteractions(accounts);
        seed.optionalAdmin(accounts, encoder, email, password).run(null);
        verify(accounts).save(argThat(a -> a.getRole().equals("ADMIN") && encoder.matches(password, a.getPasswordHash())));
        when(accounts.findByEmail(email)).thenReturn(Optional.of(new Account(email, "existing", "CUSTOMER")));
        seed.optionalAdmin(accounts, encoder, email, password).run(null);
        verify(accounts, times(1)).save(any());
    }

    @Test void registrationReportsValidationDuplicateAndStorageConflict() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(api)
                .setControllerAdvice(new com.rutvik.payment.auth.exception.AuthExceptionHandler()).build();
        var status = org.springframework.test.web.servlet.result.MockMvcResultMatchers.status();
        var error = org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.error");
        var register = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/auth/register").contentType("application/json");
        mvc.perform(register.content("{}")).andExpect(status.isBadRequest());
        verifyNoInteractions(accounts);
        var body = """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
        when(accounts.findByEmail(email)).thenReturn(Optional.of(new Account(email, "hash", "CUSTOMER")), Optional.empty());
        mvc.perform(register.content(body)).andExpect(status.isBadRequest()).andExpect(error.value("Email already registered"));
        when(accounts.saveAndFlush(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("private"));
        mvc.perform(register.content(body)).andExpect(status.isConflict()).andExpect(error.value("Account or token conflict"));
        verifyNoInteractions(sessions);
    }
}
