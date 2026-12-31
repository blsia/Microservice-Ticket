package com.example.eventticketplatform.user.web;

import com.example.eventticketplatform.common.exception.NotFoundException;
import com.example.eventticketplatform.common.security.JwtSubjects;
import com.example.eventticketplatform.user.repository.UserRepository;
import com.example.eventticketplatform.user.web.dto.UserDto;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {
    private final UserRepository userRepository;

    public UserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> me(@AuthenticationPrincipal Jwt jwt) {
        UUID id = JwtSubjects.userId(jwt);
        return userRepository.findById(id)
                .map(u -> ResponseEntity.ok(new UserDto(u.getId(), u.getName(), u.getEmail())))
                .orElseThrow(() -> new NotFoundException("User not found: " + id));
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserDto> getById(@PathVariable UUID id) {
        return userRepository.findById(id)
                .map(u -> ResponseEntity.ok(new UserDto(u.getId(), u.getName(), u.getEmail())))
                .orElseThrow(() -> new NotFoundException("User not found: " + id));
    }
}
