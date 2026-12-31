package com.example.eventticketplatform.gateway.security;

import com.example.eventticketplatform.common.security.JwtRoles;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import reactor.core.publisher.Mono;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    /**
     * Authorization rules at the edge. Every route below is also enforced in
     * the downstream service (defence in depth), but the gateway rejects bad
     * roles before the request ever reaches a service.
     *
     * - GET  /api/v1/published-events/**  public
     * - POST /api/v1/ticket-validations/** STAFF only (QR scanning burns tickets)
     * - POST /api/v1/ticket-types/**       ORGANIZER only (ownership checked in ticket-service)
     * - POST /api/v1/events/**             ORGANIZER only
     */
    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(ex -> ex
                        .pathMatchers("/actuator/health", "/actuator/info").permitAll()
                        .pathMatchers("/actuator/**", "/eureka/**").authenticated()
                        .pathMatchers("/api/v1/auth/**").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/v1/published-events/**").permitAll()
                        .pathMatchers("/api/v1/ticket-validations/**").hasRole("STAFF")
                        .pathMatchers(HttpMethod.POST, "/api/v1/ticket-types/**").hasRole("ORGANIZER")
                        .pathMatchers(HttpMethod.POST, "/api/v1/events/**").hasRole("ORGANIZER")
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(reactiveJwtConverter())))
                .build();
    }

    private Converter<Jwt, Mono<AbstractAuthenticationToken>> reactiveJwtConverter() {
        return jwt -> Mono.just(new JwtAuthenticationToken(jwt, JwtRoles.from(jwt)));
    }

    @Bean
    public ReactiveJwtDecoder reactiveJwtDecoder(
            @Value("${JWT_SECRET:dev-super-secret-jwt-key-minimum-32-bytes-long}") String secret) {
        SecretKeySpec key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return NimbusReactiveJwtDecoder.withSecretKey(key).build();
    }
}
