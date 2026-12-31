package com.example.eventticketplatform.user.service;

import com.example.eventticketplatform.user.domain.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class JwtTokenService {
    private static final Base64.Encoder B64_URL = Base64.getUrlEncoder().withoutPadding();
    private final byte[] secretBytes;
    private final long ttlSeconds;
    private final ObjectMapper objectMapper;

    public JwtTokenService(
            @Value("${JWT_SECRET:dev-super-secret-jwt-key-minimum-32-bytes-long}") String secret,
            @Value("${app.jwt.ttl-seconds:86400}") long ttlSeconds,
            ObjectMapper objectMapper) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
        this.objectMapper = objectMapper;
    }

    public String generateToken(User user) {
        try {
            long now = Instant.now().getEpochSecond();
            Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
            Map<String, Object> payload = Map.of(
                    "sub", user.getId().toString(),
                    "email", user.getEmail() != null ? user.getEmail() : "",
                    "preferred_username", user.getName(),
                    "realm_access", Map.of("roles", List.of(user.getRole())),
                    "iat", now,
                    "exp", now + ttlSeconds
            );
            String encodedHeader = B64_URL.encodeToString(objectMapper.writeValueAsBytes(header));
            String encodedPayload = B64_URL.encodeToString(objectMapper.writeValueAsBytes(payload));
            String signingInput = encodedHeader + "." + encodedPayload;

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            String signature = B64_URL.encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + signature;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign JWT", e);
        }
    }
}
