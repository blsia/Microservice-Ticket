package com.example.eventticketplatform.user.web;

import com.example.eventticketplatform.common.exception.BadRequestException;
import com.example.eventticketplatform.common.exception.ForbiddenException;
import com.example.eventticketplatform.user.config.RabbitConfig;
import com.example.eventticketplatform.user.domain.User;
import com.example.eventticketplatform.user.repository.UserRepository;
import com.example.eventticketplatform.user.service.JwtTokenService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RabbitTemplate rabbitTemplate;
    private final JwtTokenService jwtTokenService;

    public AuthController(UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          RabbitTemplate rabbitTemplate,
                          JwtTokenService jwtTokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.rabbitTemplate = rabbitTemplate;
        this.jwtTokenService = jwtTokenService;
    }

    public record RegisterRequest(
            @NotBlank String name,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6) String password,
            String role
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    @PostMapping("/register")
    @Transactional
    public ResponseEntity<Map<String, String>> register(@Valid @RequestBody RegisterRequest req) {
        if (userRepository.findByEmail(req.email().toLowerCase()).isPresent()) {
            throw new BadRequestException("Email already registered");
        }
        String role = "ORGANIZER".equalsIgnoreCase(req.role()) ? "ORGANIZER" : "USER";
        String token = UUID.randomUUID().toString();

        User user = new User();
        user.setId(UUID.randomUUID());
        user.setName(req.name().trim());
        user.setEmail(req.email().toLowerCase().trim());
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(role);
        user.setEmailVerified(false);
        user.setVerificationToken(token);
        userRepository.save(user);

        rabbitTemplate.convertAndSend(RabbitConfig.VERIFICATION_QUEUE, Map.of(
                "email", user.getEmail(),
                "token", token
        ));

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("message", "Registration successful. Please check your email to verify your account."));
    }

    @GetMapping("/verify-email")
    @Transactional
    public ResponseEntity<Map<String, String>> verifyEmail(@RequestParam String token) {
        User user = userRepository.findByVerificationToken(token)
                .orElseThrow(() -> new BadRequestException("Invalid or expired verification token"));
        user.setEmailVerified(true);
        user.setVerificationToken(null);
        userRepository.save(user);
        return ResponseEntity.ok(Map.of("message", "Email verified successfully"));
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@Valid @RequestBody LoginRequest req) {
        User user = userRepository.findByEmail(req.email().toLowerCase().trim())
                .orElseThrow(() -> new BadRequestException("Invalid email or password"));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new BadRequestException("Invalid email or password");
        }
        if (!user.isEmailVerified()) {
            throw new ForbiddenException("Email is not verified");
        }
        String jwt = jwtTokenService.generateToken(user);
        return ResponseEntity.ok(Map.of("accessToken", jwt, "tokenType", "Bearer"));
    }
}
