package com.rutvik.payment.wallet.config;
import org.springframework.context.annotation.*;
import org.springframework.web.cors.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
@Configuration public class SecurityConfig {
 @Bean SecurityFilterChain filter(HttpSecurity http) throws Exception {return http.csrf(c->c.disable()).cors(c->c.configurationSource(cors())).authorizeHttpRequests(a->a.anyRequest().permitAll()).build();}
 @Bean CorsConfigurationSource cors(){CorsConfiguration config=new CorsConfiguration();config.addAllowedOrigin("http://localhost:5173");config.addAllowedHeader("*");config.addAllowedMethod("*");UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/**",config);return source;}
}
