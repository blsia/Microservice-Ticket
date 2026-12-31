package com.example.eventticketplatform.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtRolesTest {

    @Test
    void realmRolesAreNormalisedToRolePrefixUppercase() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("11111111-1111-1111-1111-111111111111")
                .claim("realm_access", Map.of("roles", List.of("staff", "ORGANIZER", "ROLE_ADMIN", "offline_access")))
                .build();

        Set<String> authorities = JwtRoles.from(jwt).stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        assertTrue(authorities.contains("ROLE_STAFF"));
        assertTrue(authorities.contains("ROLE_ORGANIZER"));
        assertTrue(authorities.contains("ROLE_ADMIN"));
    }

    @Test
    void clientRolesAreExtractedToo() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("11111111-1111-1111-1111-111111111111")
                .claim("resource_access", Map.of(
                        "ticket-service", Map.of("roles", List.of("STAFF")),
                        "event-service", Map.of("roles", List.of("organizer"))))
                .build();

        Collection<GrantedAuthority> authorities = JwtRoles.from(jwt);
        Set<String> names = authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());

        assertTrue(names.contains("ROLE_STAFF"));
        assertTrue(names.contains("ROLE_ORGANIZER"));
    }

    @Test
    void missingClaimsYieldNoAuthorities() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none").subject("abc").build();
        assertTrue(JwtRoles.from(jwt).isEmpty());
    }

    @Test
    void hasRoleChecksAuthoritiesCaseInsensitively() {
        var buyer = new UsernamePasswordAuthenticationToken("buyer", "n",
                List.of(new SimpleGrantedAuthority("ROLE_BUYER")));
        var staff = new UsernamePasswordAuthenticationToken("staff", "n",
                List.of(new SimpleGrantedAuthority("ROLE_STAFF")));

        assertFalse(JwtSubjects.hasRole(buyer, "STAFF"));
        assertFalse(JwtSubjects.hasRole(null, "STAFF"));
        assertTrue(JwtSubjects.hasRole(staff, "STAFF"));
        assertTrue(JwtSubjects.hasRole(staff, "ROLE_STAFF"));
    }
}
