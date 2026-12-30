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

    public static Builder builder() { return new Builder(); }
    public static class Builder {
        private UUID ticketId; private TicketValidationStatus status;
        public Builder ticketId(UUID ticketId) { this.ticketId = ticketId; return this; }
        public Builder status(TicketValidationStatus status) { this.status = status; return this; }
        public TicketValidationResponseDto build() { return new TicketValidationResponseDto(ticketId, status); }
    }
}
