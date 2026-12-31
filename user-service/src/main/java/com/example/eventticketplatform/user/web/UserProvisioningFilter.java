package com.example.eventticketplatform.user.web;

import com.example.eventticketplatform.common.security.JwtSubjects;
import com.example.eventticketplatform.user.domain.User;
import com.example.eventticketplatform.user.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class UserProvisioningFilter extends OncePerRequestFilter {
    private final UserRepository userRepository;

    public UserProvisioningFilter(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getPrincipal() instanceof Jwt jwt) {
            UUID keycloakId;
            try {
                keycloakId = JwtSubjects.userId(jwt);
            } catch (IllegalArgumentException ex) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid JWT subject");
                return;
            }
            if (!userRepository.existsById(keycloakId)) {
                User user = new User();
                user.setId(keycloakId);
                Object preferred = jwt.getClaims().get("preferred_username");
                user.setName(preferred != null ? preferred.toString() : jwt.getSubject());
                user.setEmail(jwt.getClaimAsString("email"));
                try {
                    userRepository.save(user);
                } catch (DataIntegrityViolationException alreadyProvisioned) {
                    // Another concurrent first request inserted the same Keycloak subject.
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}
