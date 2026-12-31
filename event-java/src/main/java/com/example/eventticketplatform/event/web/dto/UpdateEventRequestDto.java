package com.example.eventticketplatform.event.web.dto;

import com.example.eventticketplatform.event.domain.EventStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.UUID;

public class UpdateEventRequestDto {
    @NotNull private UUID id;
    @NotBlank private String name;
    @NotNull private LocalDateTime start;
    private LocalDateTime end;
    @NotBlank private String venue;
    private LocalDateTime salesStart;
    private LocalDateTime salesEnd;
    @NotNull private EventStatus status;

    public UpdateEventRequestDto() {}
    public UUID getId() { return id; } public void setId(UUID id) { this.id = id; }
    public String getName() { return name; } public void setName(String name) { this.name = name; }
    public LocalDateTime getStart() { return start; } public void setStart(LocalDateTime start) { this.start = start; }
    public LocalDateTime getEnd() { return end; } public void setEnd(LocalDateTime end) { this.end = end; }
    public String getVenue() { return venue; } public void setVenue(String venue) { this.venue = venue; }
    public LocalDateTime getSalesStart() { return salesStart; } public void setSalesStart(LocalDateTime salesStart) { this.salesStart = salesStart; }
    public LocalDateTime getSalesEnd() { return salesEnd; } public void setSalesEnd(LocalDateTime salesEnd) { this.salesEnd = salesEnd; }
    public EventStatus getStatus() { return status; } public void setStatus(EventStatus status) { this.status = status; }
}
