package com.example.eventticketplatform.user.config;

import com.example.eventticketplatform.common.security.MvcSecurity;
import com.example.eventticketplatform.user.web.UserProvisioningFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, UserProvisioningFilter provisioningFilter) throws Exception {
        return MvcSecurity.base(http)
                .addFilterAfter(provisioningFilter, BearerTokenAuthenticationFilter.class)
                .build();
    }
}
