package com.example.eventticketplatform.ticket.domain;

import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.user.domain.User;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class CreateEventRequest {
    private String name;
    private LocalDateTime start;
    private LocalDateTime end;
    private String venue;
    private LocalDateTime salesStart;
    private LocalDateTime salesEnd;
    private EventStatus status;
    private User organizer;
    private List<CreateTicketTypeRequest> ticketTypes = new ArrayList<>();
}
