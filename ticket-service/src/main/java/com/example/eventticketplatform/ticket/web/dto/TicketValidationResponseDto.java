package com.example.eventticketplatform.ticket.web.dto;

import com.example.eventticketplatform.ticket.domain.TicketValidationStatus;
import java.util.UUID;

public class TicketValidationResponseDto {
    private UUID ticketId;
    private TicketValidationStatus status;

    public TicketValidationResponseDto() {}
    public TicketValidationResponseDto(UUID ticketId, TicketValidationStatus status) {
        this.ticketId = ticketId; this.status = status;
    }
    public UUID getTicketId() { return ticketId; } public void setTicketId(UUID ticketId) { this.ticketId = ticketId; }
    public TicketValidationStatus getStatus() { return status; } public void setStatus(TicketValidationStatus status) { this.status = status; }
}
