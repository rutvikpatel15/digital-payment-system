package com.rutvik.payment.local;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ContractTest {
    @RestController
    static class Failures {
        @GetMapping("/typed/{id}") void typed(@PathVariable UUID id) {}
        @GetMapping("/duplicate") void duplicate() { throw new org.springframework.dao.DuplicateKeyException("private SQL"); }
        @GetMapping("/missing") void missing() { throw new org.springframework.dao.EmptyResultDataAccessException(1); }
        @GetMapping("/invalid") void invalid() { throw new IllegalArgumentException("Invalid pagination"); }
        @GetMapping("/declined") void declined() { throw new IllegalStateException("Insufficient balance"); }
    }

    @Test void persistenceErrorsHaveStablePublicMessages() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Failures()).setControllerAdvice(new ApiErrors()).build();
        mvc.perform(get("/duplicate")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Record already exists"));
        mvc.perform(get("/missing")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Record not found"));
    }

    @Test void unexpectedFailureDoesNotLeakTraceIntoNextRequest() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        request.addHeader(CorrelationFilter.HEADER, "x".repeat(36));
        var failure = new java.io.IOException("fixture");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new CorrelationFilter().doFilter(
                request, response, (input,output) -> {
                    String id = response.getHeader(CorrelationFilter.HEADER);
                    assertThat(UUID.fromString(id)).isNotNull();
                    assertThat(org.slf4j.MDC.get("requestId")).isEqualTo(id);
                    throw failure;
                })).isSameAs(failure);
        assertThat(org.slf4j.MDC.get("requestId")).isNull();
    }

    @Test void traceIsBoundedAndRestoredAndBindingErrorsDoNotEchoInput() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Failures()).addFilters(new CorrelationFilter())
                .setControllerAdvice(new ApiErrors()).build();
        String id = UUID.randomUUID().toString();
        try (var ignored = org.slf4j.MDC.putCloseable("requestId","parent")) {
            mvc.perform(get("/invalid").header(CorrelationFilter.HEADER,id))
                    .andExpect(status().isBadRequest()).andExpect(header().string(CorrelationFilter.HEADER,id));
            assertThat(org.slf4j.MDC.get("requestId")).isEqualTo("parent");
        }
        var response = mvc.perform(get("/typed/private-value").header(CorrelationFilter.HEADER,"invalid"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Validation failed"))
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("private-value");
        assertThat(UUID.fromString(response.getHeader(CorrelationFilter.HEADER))).isNotNull();
        assertThat(org.slf4j.MDC.get("requestId")).isNull();
    }

    @Test void errorContractRetainsMessageTimeAndStatus() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Failures()).setControllerAdvice(new ApiErrors()).build();
        mvc.perform(get("/invalid")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid pagination")).andExpect(jsonPath("$.time").isString());
        mvc.perform(get("/declined")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Insufficient balance")).andExpect(jsonPath("$.time").isString());
    }

    @Test void nonPendingNotificationsKeepLegacyTopicAndPerformNoWrites() {
        var db = mock(JdbcTemplate.class);
        var repo = mock(PaymentRepository.class);
        var service = new WalletService(db, repo);
        for (String status : List.of("FAILED","CANCELLED","PARTIALLY_REFUNDED","REFUNDED","CONFIRMED")) {
            var id = UUID.randomUUID();
            when(repo.lock(id)).thenReturn(Map.of("status",status));
            assertThat(service.settle(id)).isEqualTo("payment." + status);
            verify(repo).lock(id);
        }
        verifyNoMoreInteractions(repo, db);
    }
}
