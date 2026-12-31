package com.example.eventticketplatform.common.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Extracts roles from Keycloak realm_access.roles, and (when the token carries
 * them) resource_access.*.roles, so both realm roles and client roles work.
 * Authorities are always normalised to ROLE_<UPPERCASE> so hasRole("STAFF")
 * works consistently in MVC services and the reactive gateway.
 */
public final class JwtRoles {
    private JwtRoles() {}

    public static Collection<GrantedAuthority> from(Jwt jwt) {
        Set<String> authorityNames = new LinkedHashSet<>();
        collectRoles(jwt.getClaims().get("realm_access"), authorityNames);

        Object resourceAccessObj = jwt.getClaims().get("resource_access");
        if (resourceAccessObj instanceof Map<?, ?> resourceAccess) {
            for (Object client : resourceAccess.values()) {
                collectRoles(client, authorityNames);
            }
        }

        return authorityNames.stream()
                .map(SimpleGrantedAuthority::new)
                .map(GrantedAuthority.class::cast)
                .toList();
    }

    private static void collectRoles(Object access, Set<String> out) {
        if (!(access instanceof Map<?, ?> accessMap)) {
            return;
        }
        Object rolesObj = accessMap.get("roles");
        if (!(rolesObj instanceof List<?> roles)) {
            return;
        }
        for (Object role : roles) {
            if (role instanceof String name && !name.isBlank()) {
                out.add(authorityName(name));
            }
        }
    }

    private static String authorityName(String role) {
        String upper = role.trim().toUpperCase();
        return upper.startsWith("ROLE_") ? upper : "ROLE_" + upper;
    }
}
