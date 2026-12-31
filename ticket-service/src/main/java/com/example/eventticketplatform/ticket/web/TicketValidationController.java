package com.example.eventticketplatform.ticket.web;

import com.example.eventticketplatform.ticket.service.impl.TicketValidationServiceImpl;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationRequestDto;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationResponseDto;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ticket-validations")
public class TicketValidationController {
    public TicketValidationController(TicketValidationServiceImpl ticketValidationService) {
        this.ticketValidationService = ticketValidationService;
    }
    private final TicketValidationServiceImpl ticketValidationService;

    @PostMapping
    public ResponseEntity<TicketValidationResponseDto> validate(@Valid @RequestBody TicketValidationRequestDto request) {
        return ResponseEntity.ok(ticketValidationService.validate(request.getId(), request.getMethod()));
    }
}
