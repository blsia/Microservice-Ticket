package com.example.eventticketplatform.ticket.web;

import com.example.eventticketplatform.common.exception.NotFoundException;
import com.example.eventticketplatform.common.security.JwtSubjects;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.service.impl.QrCodeServiceImpl;
import com.example.eventticketplatform.ticket.service.impl.TicketServiceImpl;
import com.example.eventticketplatform.ticket.web.dto.PurchaseTicketRequest;
import com.example.eventticketplatform.ticket.web.dto.TicketDetailsDto;
import com.example.eventticketplatform.ticket.web.dto.TicketSummaryDto;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets")
public class TicketController {
    public TicketController(TicketServiceImpl ticketService, TicketMapper ticketMapper, QrCodeServiceImpl qrCodeService) {
        this.ticketService = ticketService;
        this.ticketMapper = ticketMapper;
        this.qrCodeService = qrCodeService;
    }
    private final TicketServiceImpl ticketService;
    private final TicketMapper ticketMapper;
    private final QrCodeServiceImpl qrCodeService;

    @GetMapping
    public ResponseEntity<Page<TicketSummaryDto>> listTickets(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(page = 0, size = 8) Pageable pageable) {
        UUID userId = JwtSubjects.userId(jwt);
        return ResponseEntity.ok(ticketService.listTickets(userId, pageable).map(ticketMapper::toSummaryDto));
    }

    @PostMapping("/purchase")
    public ResponseEntity<TicketDetailsDto> purchase(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody PurchaseTicketRequest request) {
        UUID userId = JwtSubjects.userId(jwt);
        Ticket ticket = ticketService.purchaseTicket(userId, request.getTicketTypeId());
        return new ResponseEntity<>(ticketMapper.toDto(ticket), HttpStatus.CREATED);
    }

    @GetMapping("/{ticketId}")
    public ResponseEntity<TicketDetailsDto> getTicket(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ticketId) {
        UUID userId = JwtSubjects.userId(jwt);
        Ticket ticket = ticketService.getTicketById(ticketId, userId);
        return ResponseEntity.ok(ticketMapper.toDto(ticket));
    }

    @GetMapping(path = "/{ticketId}/qr-codes", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> getTicketQr(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ticketId) {
        // ensure ownership
        UUID userId = JwtSubjects.userId(jwt);
        ticketService.getTicketById(ticketId, userId);

        byte[] qrImage = qrCodeService.getQrCodeImageByTicketId(ticketId)
                .orElseThrow(() -> new NotFoundException("QR code not found for ticket: " + ticketId));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_PNG_VALUE).body(qrImage);
    }
}
