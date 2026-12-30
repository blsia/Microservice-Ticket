package com.example.eventticketplatform.ticket.web;

import com.example.eventticketplatform.common.exception.TicketNotFoundException;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.service.QrCodeService;
import com.example.eventticketplatform.ticket.service.TicketService;
import com.example.eventticketplatform.ticket.web.dto.TicketDetailsDto;
import com.example.eventticketplatform.ticket.web.dto.TicketSummaryDto;
import com.example.eventticketplatform.ticket.web.TicketMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(path = "/api/v1/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService ticketService;
    private final TicketMapper ticketMapper;
    private final QrCodeService qrCodeService;

    @GetMapping
    public ResponseEntity<org.springframework.data.domain.Page<TicketSummaryDto>> listTickets(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(page = 0, size = 8) Pageable pageable
    ) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(
                ticketService.listTickets(userId, pageable)
                        .map(ticketMapper::toSummaryDto)
        );
    }

    @GetMapping(path = "/{ticketId}")
    public ResponseEntity<TicketDetailsDto> getTicket(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID ticketId
    ) {
        Ticket ticket = ticketService.getTicketById(ticketId);
        return ResponseEntity.ok(ticketMapper.toDto(ticket));
    }

    @GetMapping(path = "/{ticketId}/qr-codes", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> getTicketQr(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID ticketId
    ) {
        byte[] qrImage = qrCodeService.getQrCodeImageByTicketId(ticketId)
                .orElseThrow(() -> new TicketNotFoundException(
                        String.format("Ticket with id '%s' not found", ticketId))
                );
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_PNG_VALUE)
                .body(qrImage);
    }

}
