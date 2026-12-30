package com.example.eventticketplatform.ticket.web.dto;

import com.example.eventticketplatform.ticket.domain.TicketValidationMethod;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public class TicketValidationRequestDto {
    @NotNull
    private UUID id;
    @NotNull
    private TicketValidationMethod method;

    public TicketValidationRequestDto() {}
    public UUID getId() { return id; } public void setId(UUID id) { this.id = id; }
    public TicketValidationMethod getMethod() { return method; } public void setMethod(TicketValidationMethod method) { this.method = method; }
}
