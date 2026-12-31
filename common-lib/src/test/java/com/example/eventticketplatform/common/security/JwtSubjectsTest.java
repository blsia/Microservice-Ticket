package com.example.eventticketplatform.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtSubjectsTest {

    @Test
    void nonUuidSubjectIsRejectedWithIllegalArgumentException() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("not-a-uuid")
                .build();

        IllegalArgumentException exception =
                assertThrows(IllegalArgumentException.class, () -> JwtSubjects.userId(jwt));

        assertEquals("Invalid JWT subject", exception.getMessage());
        assertNotNull(exception.getCause());
    }
}
