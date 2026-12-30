package com.example.eventticketplatform.ticket.web;

import com.example.eventticketplatform.ticket.domain.TicketValidationMethod;
import com.example.eventticketplatform.ticket.service.TicketValidationService;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationRequestDto;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationResponseDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(path = "/api/v1/ticket-validations")
@RequiredArgsConstructor
public class TicketValidationController {

    private final TicketValidationService ticketValidationService;

    @PostMapping
    public ResponseEntity<TicketValidationResponseDto> validate(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody TicketValidationRequestDto request
    ) {
        UUID id = request.getId();
        TicketValidationMethod method = request.getMethod();
        TicketValidationResponseDto response = ticketValidationService.validate(id, method);
        return ResponseEntity.ok(response);
    }

}
