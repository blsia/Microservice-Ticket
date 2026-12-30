package com.example.eventticketplatform.ticket.web.dto;

import com.example.eventticketplatform.ticket.domain.TicketStatus;
import java.util.UUID;

public class TicketSummaryDto {
    private UUID id;
    private TicketStatus status;
    private UUID ticketTypeId;
    private String ticketTypeName;
    private UUID eventId;

    public TicketSummaryDto() {}
    public UUID getId() { return id; } public void setId(UUID id) { this.id = id; }
    public TicketStatus getStatus() { return status; } public void setStatus(TicketStatus status) { this.status = status; }
    public UUID getTicketTypeId() { return ticketTypeId; } public void setTicketTypeId(UUID ticketTypeId) { this.ticketTypeId = ticketTypeId; }
    public String getTicketTypeName() { return ticketTypeName; } public void setTicketTypeName(String ticketTypeName) { this.ticketTypeName = ticketTypeName; }
    public UUID getEventId() { return eventId; } public void setEventId(UUID eventId) { this.eventId = eventId; }
}
