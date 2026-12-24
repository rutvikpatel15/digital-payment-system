package com.rutvik.payment.local;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProfileServiceTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final ProfileService profiles = new ProfileService(db);
    private final UUID owner = UUID.randomUUID();

    private Jwt principal(UUID id, String role) {
        return Jwt.withTokenValue("test").header("alg", "HS256")
                .subject(id.toString()).claim("role", role).build();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   ", "x"})
    void rejectsInvalidNameBeforeWriting(String input) {
        String name = "x".equals(input) ? input.repeat(121) : input;
        var update = new ProfileController.ProfileUpdate(name, null);
        assertThrows(IllegalArgumentException.class,
                () -> profiles.update(owner, update, principal(owner, "CUSTOMER")));
        verifyNoInteractions(db);
    }

    @Test
    void adminReadDoesNotGrantAnotherCustomerAccessToCachedProfile() {
        assertNotNull(profiles.get(owner, principal(UUID.randomUUID(), "ADMIN")));
        var error = assertThrows(ResponseStatusException.class,
                () -> profiles.get(owner, principal(UUID.randomUUID(), "CUSTOMER")));
        assertEquals(403, error.getStatusCode().value());
    }

    @Test
    void missingTransferAmountIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> MoneyPolicy.requireAmount(null));
    }
}
