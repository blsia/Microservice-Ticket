package com.example.eventticketplatform.event.client;

import com.example.eventticketplatform.event.client.dto.UserDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

@FeignClient(name = "user-service", path = "/api/v1/users", fallback = UserClientFallback.class)
public interface UserClient {
    @GetMapping("/{id}")
    UserDto getUserById(@PathVariable("id") UUID id);
}
