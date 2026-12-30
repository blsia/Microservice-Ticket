package com.example.eventticketplatform.ticket.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public class TicketTypeDto {
    private UUID id;
    @NotBlank private String name;
    @NotNull private BigDecimal price;
    private String description;
    private Integer totalAvailable;
    @NotNull private UUID eventId;

    public TicketTypeDto() {}
    public UUID getId() { return id; } public void setId(UUID id) { this.id = id; }
    public String getName() { return name; } public void setName(String name) { this.name = name; }
    public BigDecimal getPrice() { return price; } public void setPrice(BigDecimal price) { this.price = price; }
    public String getDescription() { return description; } public void setDescription(String description) { this.description = description; }
    public Integer getTotalAvailable() { return totalAvailable; } public void setTotalAvailable(Integer totalAvailable) { this.totalAvailable = totalAvailable; }
    public UUID getEventId() { return eventId; } public void setEventId(UUID eventId) { this.eventId = eventId; }
}
