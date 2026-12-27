package com.rutvik.payment.local;

import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.*;

@Configuration
public class SecurityConfiguration {
  @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(10); }
  @Bean SecretKey jwtKey(@Value("${JWT_SECRET}") String value) {
    byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
    if(bytes.length<32) throw new IllegalArgumentException("JWT_SECRET must contain at least 32 UTF-8 bytes");
    return new SecretKeySpec(bytes,"HmacSHA256");
  }
  @Bean JwtEncoder jwtEncoder(SecretKey key) { return new NimbusJwtEncoder(new com.nimbusds.jose.jwk.source.ImmutableSecret<>(key)); }
  @Bean JwtDecoder jwtDecoder(SecretKey key) { return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build(); }
  @Bean JwtAuthenticationConverter roleConverter() {
    JwtAuthenticationConverter converter=new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(jwt->List.of(new SimpleGrantedAuthority("ROLE_"+jwt.getClaimAsString("role"))));
    return converter;
  }
  @Bean SecurityFilterChain filterChain(HttpSecurity http,JwtAuthenticationConverter roles) throws Exception {
    http.csrf(csrf->csrf.disable()).cors(Customizer.withDefaults())
      .authorizeHttpRequests(auth->auth
        .requestMatchers(HttpMethod.OPTIONS,"/**").permitAll()
        .requestMatchers(HttpMethod.POST,"/api/v1/auth/register","/api/v1/auth/login","/api/v1/auth/refresh").permitAll()
        .requestMatchers("/actuator/health/**","/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html").permitAll()
        
        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
        .anyRequest().authenticated())
      .oauth2ResourceServer(oauth->oauth.jwt(jwt->jwt.jwtAuthenticationConverter(roles)));
    return http.build();
  }
  @Bean CorsConfigurationSource corsConfigurationSource(@Value("${local.cors-origin:http://localhost:5181}") String origin) {
    CorsConfiguration config=new CorsConfiguration();
    config.setAllowedOrigins(List.of(origin));
    config.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
    config.setAllowedHeaders(List.of("Authorization","Content-Type","Idempotency-Key",CorrelationFilter.HEADER));
    config.setExposedHeaders(List.of(CorrelationFilter.HEADER));
    UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**",config);
    return source;
  }
}
