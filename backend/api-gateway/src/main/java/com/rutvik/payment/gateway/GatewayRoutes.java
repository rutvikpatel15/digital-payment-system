package com.rutvik.payment.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import reactor.core.publisher.Flux;

@Configuration
public class GatewayRoutes {
  @Bean RouteLocator routes(RouteLocatorBuilder builder,@Value("${WALLET_URL:http://localhost:8083}") String walletUrl,@Value("${AUTH_URL:http://localhost:8081}") String authUrl,@Value("${PAYMENT_URL:http://localhost:8084}") String paymentUrl,@Value("${USER_URL:http://localhost:8082}") String userUrl,@Value("${NOTIFICATION_URL:http://localhost:8086}") String notificationUrl,@Value("${LEDGER_URL:http://localhost:8085}") String ledgerUrl){
    return builder.routes().route("wallet",route->route.path("/api/v1/wallets/**").uri(walletUrl)).route("auth",route->route.path("/api/v1/auth/**").uri(authUrl)).route("payments",route->route.path("/api/v1/payments/**").uri(paymentUrl)).route("users",route->route.path("/api/v1/users/**").uri(userUrl)).route("notifications",route->route.path("/api/v1/notifications/**").uri(notificationUrl)).route("ledger",route->route.path("/api/v1/ledger/**").uri(ledgerUrl)).build();
  }
  @Bean SecurityWebFilterChain security(ServerHttpSecurity http){
    return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
      .authorizeExchange(exchanges->exchanges
        .pathMatchers(HttpMethod.OPTIONS,"/**").permitAll()
        .pathMatchers(HttpMethod.POST,"/api/v1/auth/register","/api/v1/auth/login","/api/v1/auth/refresh","/api/v1/auth/logout").permitAll()
        .pathMatchers("/actuator/health/**").permitAll()
        .pathMatchers("/api/v1/ledger/**","/api/v1/notifications/**").hasAuthority("ROLE_ADMIN")
        .anyExchange().authenticated())
      .oauth2ResourceServer(oauth2->oauth2.jwt(jwt->jwt.jwtAuthenticationConverter(roleConverter()))).build();
  }
  private ReactiveJwtAuthenticationConverter roleConverter(){
    ReactiveJwtAuthenticationConverter converter=new ReactiveJwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(jwt->Flux.<GrantedAuthority>just(new SimpleGrantedAuthority("ROLE_"+jwt.getClaimAsString("role"))));
    return converter;
  }
  @Bean ReactiveJwtDecoder jwtDecoder(@Value("${JWT_SECRET}") String secret){
    byte[] bytes=secret.getBytes(StandardCharsets.UTF_8);
    if(bytes.length<32)throw new IllegalArgumentException("JWT_SECRET must have at least 32 bytes");
    return NimbusReactiveJwtDecoder.withSecretKey(new SecretKeySpec(bytes,"HmacSHA256")).macAlgorithm(MacAlgorithm.HS256).build();
  }
}
