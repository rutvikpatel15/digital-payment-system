package com.rutvik.payment.local;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Restrict caller-supplied tracing data to canonical UUIDs, including on authentication failures. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
final class CorrelationFilter extends OncePerRequestFilter {
    static final String HEADER = "X-Correlation-ID";
    private static final Logger log = LoggerFactory.getLogger(CorrelationFilter.class);

    private static String normalize(String candidate) {
        if (candidate != null && candidate.length() == 36) {
            try {
                String canonical = UUID.fromString(candidate).toString();
                if (canonical.equalsIgnoreCase(candidate)) return canonical;
            } catch (IllegalArgumentException ignored) {
                // Do not echo invalid or sensitive input.
            }
        }
        return UUID.randomUUID().toString();
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws IOException, ServletException {
        String previous = MDC.get("requestId");
        String requestId = normalize(request.getHeader(HEADER));
        response.setHeader(HEADER, requestId);
        MDC.put("requestId", requestId);
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException failure) {
            log.atError().addKeyValue("exception", failure.getClass().getSimpleName()).log("HTTP handler failed");
            throw failure;
        } finally {
            if (previous == null) MDC.remove("requestId");
            else MDC.put("requestId", previous);
        }
    }
}
