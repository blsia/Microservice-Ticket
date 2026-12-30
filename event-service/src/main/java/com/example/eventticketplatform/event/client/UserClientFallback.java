package com.example.eventticketplatform.event.client;

import com.example.eventticketplatform.event.client.dto.UserDto;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class UserClientFallback implements UserClient {
    @Override
    public UserDto getUserById(UUID id) {
        // Fallback: allow event operations to continue when user-service is unavailable.
        // JWT subject is already trusted by gateway/service security.
        return new UserDto(id, "unknown", null);
    }
}
