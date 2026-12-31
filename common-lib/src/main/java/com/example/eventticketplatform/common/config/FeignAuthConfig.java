package com.example.eventticketplatform.common.config;

import feign.RequestInterceptor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Propagates incoming Bearer JWT to downstream services for service-to-service calls.
 * Only active when Feign is on the classpath (ticket-service).
 */
@Configuration
@ConditionalOnClass(RequestInterceptor.class)
public class FeignAuthConfig {
    @Bean
    public RequestInterceptor bearerTokenPropagator() {
        return template -> {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof JwtAuthenticationToken jwtAuth) {
                template.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtAuth.getToken().getTokenValue());
            }
        };
    }
}
