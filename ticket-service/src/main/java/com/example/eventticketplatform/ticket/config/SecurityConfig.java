package com.example.eventticketplatform.ticket.config;

import com.example.eventticketplatform.common.security.MvcSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return MvcSecurity.base(http, auth -> auth
                        // Scanning a QR burns the ticket: staff only.
                        .requestMatchers("/api/v1/ticket-validations/**").hasRole("STAFF")
                        // Creating ticket types is an organizer action; ownership of the
                        // event is verified in TicketServiceImpl against the JWT subject.
                        .requestMatchers(HttpMethod.POST, "/api/v1/ticket-types/**").hasRole("ORGANIZER"))
                .build();
    }
}
