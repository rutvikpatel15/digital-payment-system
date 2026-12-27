package com.rutvik.payment.gateway;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.context.ApplicationContext;
import java.time.Duration;

@SpringBootTest(properties = {"JWT_SECRET=fixture-fixture-fixture-fixture-1234", "spring.main.web-application-type=reactive"})
class GatewayTest {
    @Autowired ApplicationContext context;
    @Autowired RouteLocator routes;

    @Test void allServiceRoutesRegistered() {
        var ids = routes.getRoutes().map(route -> route.getId()).collectList().block(Duration.ofSeconds(5));
        assertTrue(ids.containsAll(List.of("wallet","auth","payments","users","notifications","ledger")));
    }

    @Test void privateAndAdministrativeRoutesRejectAnonymousAndMalformedCredentials() {
        var client = WebTestClient.bindToApplicationContext(context).build();
        for (var resource : List.of("wallets","users","payments","ledger","notifications")) {
            client.get().uri("/api/v1/" + resource + "/fixture").exchange().expectStatus().isUnauthorized();
        }
        client.get().uri("/api/v1/auth/me").headers(h -> h.setBearerAuth("invalid")).exchange()
                .expectStatus().isUnauthorized();
        assertThrows(IllegalArgumentException.class, () -> new GatewayRoutes().jwtDecoder("short"));
    }

    @Test void signedCustomerAndAdminClaimsEnforceDifferentAccess() throws Exception {
        var proxy = context.getBean(org.springframework.security.web.server.WebFilterChainProxy.class);
        // Terminate after security so a permitted request cannot contact a downstream service.
        var client = WebTestClient.bindToWebHandler(exchange -> exchange.getResponse().setComplete())
                .webFilter(proxy).build();
        for (var role : List.of("CUSTOMER", "ADMIN")) {
            var claims = new com.nimbusds.jwt.JWTClaimsSet.Builder().subject("fixture").claim("role", role)
                    .expirationTime(Date.from(java.time.Instant.now().plusSeconds(300))).build();
            var token = new com.nimbusds.jwt.SignedJWT(
                    new com.nimbusds.jose.JWSHeader(com.nimbusds.jose.JWSAlgorithm.HS256), claims);
            token.sign(new com.nimbusds.jose.crypto.MACSigner("fixture-fixture-fixture-fixture-1234"));
            for (var resource : List.of("ledger", "notifications", "wallets")) {
                boolean allowed = role.equals("ADMIN") || resource.equals("wallets");
                client.get().uri("/api/v1/" + resource + "/fixture")
                        .headers(h -> h.setBearerAuth(token.serialize())).exchange()
                        .expectStatus().isEqualTo(allowed ? 200 : 403);
            }
        }
    }
}
