package com.example.eventticketplatform.event.domain.dtos;

import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.ticket.domain.CreateTicketTypeRequest;
import com.example.eventticketplatform.ticket.web.dto.CreateTicketTypeRequestDto;
import com.example.eventticketplatform.user.domain.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
@Data
@AllArgsConstructor
@NoArgsConstructor
public class CreateEventRequestDto {
    @NotBlank(message = "Event name require")
    private String name;

    private LocalDateTime start;
    private LocalDateTime end;

    @NotBlank(message = "venue name require")
    private String venue;

    private LocalDateTime salesStart;
    private LocalDateTime salesEnd;

    @NotNull(message = "Event status must be provided")
    private EventStatus status;

    @NotEmpty(message = "At least one ticket type is required")
    @Valid
    private List<CreateTicketTypeRequestDto> ticketTypes = new ArrayList<>();
}

