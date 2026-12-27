package com.rutvik.payment.user;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import static org.mockito.Mockito.*;
import com.rutvik.payment.user.controller.ProfileController;
import com.rutvik.payment.user.dto.ProfileRequest;
import com.rutvik.payment.user.repository.ProfileRepository;
import com.rutvik.payment.user.service.ProfileService;

class ProfileContractTest {
    @Test void createThenChangeAndRemovePhone() {
        var repo = mock(ProfileRepository.class);
        var api = new ProfileController(new ProfileService(repo));
        var id = UUID.randomUUID();
        when(repo.save(any())).thenAnswer(call -> call.getArgument(0));
        assertThrows(IllegalArgumentException.class, () -> api.get(id));
        var created = api.upsert(id, new ProfileRequest(" Ada ", " 1234567 "));
        assertEquals(id, created.getId());
        assertEquals("Ada", created.getDisplayName());
        assertEquals("1234567", created.getPhone());
        when(repo.findById(id)).thenReturn(Optional.of(created));
        assertSame(created, api.upsert(id, new ProfileRequest("Grace", null)));
        assertNull(api.get(id).getPhone());
        assertEquals("Grace", api.get(id).getDisplayName());
        verify(repo, times(2)).save(created);
    }

    @Test void missingProfileAndInvalidPhoneHaveDistinctStatuses() throws Exception {
        var repo = mock(ProfileRepository.class);
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new ProfileController(new ProfileService(repo)))
                .setControllerAdvice(new com.rutvik.payment.user.exception.ProfileExceptionHandler()).build();
        var url = "/api/v1/users/" + UUID.randomUUID();
        var status = org.springframework.test.web.servlet.result.MockMvcResultMatchers.status();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url))
                .andExpect(status.isNotFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.error").value("Profile not found"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url)
                .contentType("application/json").content("""
                        {"displayName":"Ada","phone":"invalid"}
                        """)).andExpect(status.isBadRequest());
        verify(repo, never()).save(any());
    }
}
