package com.example.eventticketplatform.ticket.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public class TicketDetailsDto extends TicketSummaryDto {
    private UUID purchaserId;
    private LocalDateTime createdAt;

    public TicketDetailsDto() {}
    public UUID getPurchaserId() { return purchaserId; } public void setPurchaserId(UUID purchaserId) { this.purchaserId = purchaserId; }
    public LocalDateTime getCreatedAt() { return createdAt; } public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
