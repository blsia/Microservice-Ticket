package com.example.eventticketplatform.common.web;

import com.example.eventticketplatform.common.service.HealthService;
import com.example.eventticketplatform.common.web.dto.HealthResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HealthController {

    private final HealthService healthService;

    @GetMapping({"/api/v1/health", "/health"})
    public ResponseEntity<HealthResponseDto> health() {
        if (healthService.isDatabaseHealthy()) {
            return ResponseEntity.ok(HealthResponseDto.up());
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(HealthResponseDto.down());
    }
}
