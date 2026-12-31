package com.example.eventticketplatform.common.security;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;

/**
 * Common stateless resource-server setup for the MVC services. Each service adds
 * only its extra authorization rules (and filters) before the default authenticated rule.
 *
 * Access denied (403) and unauthenticated (401) responses are left to Spring
 * Security's default entry points; services return JSON bodies for business
 * errors via GlobalExceptionHandler, and service-level ownership checks throw
 * ForbiddenException for the same 403 contract.
 */
public final class MvcSecurity {
    private MvcSecurity() {}

    public static HttpSecurity base(HttpSecurity http) throws Exception {
        return base(http, auth -> {});
    }

    public static HttpSecurity base(HttpSecurity http,
            Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> extraRules)
            throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/actuator/**").permitAll();
                    extraRules.customize(auth);
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth -> oauth.jwt(
                        jwt -> jwt.jwtAuthenticationConverter(new JwtAuthenticationConverter())));
    }
}
