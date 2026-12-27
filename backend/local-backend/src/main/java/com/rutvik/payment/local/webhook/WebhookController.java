package com.rutvik.payment.local.webhook;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/webhooks")
@Tag(name="Webhooks", description="Bearer-authenticated subscriptions owned by the current subject")
public class WebhookController {
    public record Endpoint(@NotBlank @Size(max=1024) String destination) {}
    public record State(@NotNull Boolean enabled) {}
    public record Subscription(UUID id, String destination, boolean enabled, Instant createdAt) {}
    public record Issued(Subscription subscription, String secret) {
        @Override public String toString() { return "Issued[redacted]"; }
    }
    public record Delivery(UUID id, UUID eventId, String type, String status, int attempts,
                           Instant createdAt, Instant dueAt) {}
    public record Attempt(int attempt, String outcome, Integer httpStatus, Instant startedAt, Instant finishedAt) {}

    private final WebhookSubscriptions subscriptions;

    WebhookController(WebhookSubscriptions subscriptions) {
        this.subscriptions = subscriptions;
    }

    private UUID owner(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Register an allowlisted URL and return its signing secret once")
    public Issued register(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Endpoint input) {
        return subscriptions.register(owner(jwt), input);
    }

    @GetMapping
    public List<Subscription> list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        return subscriptions.list(owner(jwt), page, size);
    }

    @PutMapping("/{id}")
    @Operation(summary="Replace destination and rotate its signing key")
    public Issued replace(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                          @Valid @RequestBody Endpoint input) {
        return subscriptions.replace(owner(jwt), id, input);
    }

    @PostMapping("/{id}/rotate")
    @Operation(summary="Invalidate the previous secret and return its replacement once")
    public Issued rotate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return subscriptions.rotate(owner(jwt), id);
    }

    @PutMapping("/{id}/state")
    public Subscription state(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                              @Valid @RequestBody State input) {
        return subscriptions.state(owner(jwt), id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        subscriptions.delete(owner(jwt), id);
    }

    @GetMapping("/{id}/deliveries")
    @Operation(summary="List deliveries, optionally limited to dead letters with failed=true")
    public List<Delivery> deliveries(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestParam(defaultValue="false") boolean failed, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) {
        return subscriptions.deliveries(owner(jwt), id, failed, page, size);
    }

    @GetMapping("/{id}/deliveries/{delivery}/attempts")
    public List<Attempt> attempts(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @PathVariable UUID delivery, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) {
        return subscriptions.attempts(owner(jwt), id, delivery, page, size);
    }

    @PostMapping("/{id}/deliveries/{delivery}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary="Schedule a fresh attempt cycle for an enabled subscription's dead letter")
    public void retry(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID delivery) {
        subscriptions.retry(owner(jwt), id, delivery);
    }
}
