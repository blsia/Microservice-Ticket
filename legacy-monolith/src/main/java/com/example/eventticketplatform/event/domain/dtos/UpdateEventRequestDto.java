package com.example.eventticketplatform.event.domain.dtos;

import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.ticket.web.dto.UpdateTicketTypesRequestDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class UpdateEventRequestDto {
    @NotNull(message = "Event ID is required")
    private UUID id;

    @NotBlank(message = "Event name is required")
    private String name;

    private LocalDateTime start;
    private LocalDateTime end;

    @NotBlank(message = "Venue name is required")
    private String venue;

    private LocalDateTime salesStart;
    private LocalDateTime salesEnd;

    @NotNull(message = "Event status must be provided")
    private EventStatus status;

    @Valid
    private List<UpdateTicketTypesRequestDto> ticketTypes = new ArrayList<>();
}
