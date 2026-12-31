package com.example.eventticketplatform.common.security;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;

/**
 * Common stateless resource-server setup for the MVC services. Each service adds
 * only its extra authorization rules (and filters) before the default authenticated rule.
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
