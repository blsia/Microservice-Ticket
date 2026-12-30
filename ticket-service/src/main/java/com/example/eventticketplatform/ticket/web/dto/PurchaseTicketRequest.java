package com.example.eventticketplatform.ticket.web.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public class PurchaseTicketRequest {
    @NotNull
    private UUID ticketTypeId;

    public PurchaseTicketRequest() {}
    public UUID getTicketTypeId() { return ticketTypeId; }
    public void setTicketTypeId(UUID ticketTypeId) { this.ticketTypeId = ticketTypeId; }
}
