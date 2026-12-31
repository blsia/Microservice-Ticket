package com.example.eventticketplatform.ticket.web;

import com.example.eventticketplatform.common.security.JwtSubjects;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.service.impl.TicketServiceImpl;
import com.example.eventticketplatform.ticket.web.dto.TicketTypeDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/ticket-types")
public class TicketTypeController {
    public TicketTypeController(TicketServiceImpl ticketService, TicketMapper ticketMapper) {
        this.ticketService = ticketService;
        this.ticketMapper = ticketMapper;
    }
    private final TicketServiceImpl ticketService;
    private final TicketMapper ticketMapper;

    @PostMapping
    public ResponseEntity<TicketTypeDto> create(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody TicketTypeDto dto) {
        UUID organizerId = JwtSubjects.userId(jwt);
        TicketType created = ticketService.createTicketType(ticketMapper.fromDto(dto), organizerId);
        return new ResponseEntity<>(ticketMapper.toDto(created), HttpStatus.CREATED);
    }

    @GetMapping
    public ResponseEntity<List<TicketTypeDto>> listByEvent(@RequestParam UUID eventId) {
        return ResponseEntity.ok(ticketService.listTicketTypesForEvent(eventId).stream().map(ticketMapper::toDto).toList());
    }
}
