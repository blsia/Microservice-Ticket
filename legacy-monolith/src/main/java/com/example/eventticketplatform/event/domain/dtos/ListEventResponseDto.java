package com.example.eventticketplatform.event.domain.dtos;

import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.ticket.web.dto.ListEventTicketTypeResponseDto;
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
public class ListEventResponseDto {
    private UUID id;
    private String name;
    private LocalDateTime start;
    private LocalDateTime end;
    private String venue;
    private LocalDateTime salesStart;
    private LocalDateTime salesEnd;
    private EventStatus status;
    private List<ListEventTicketTypeResponseDto> ticketTypes = new ArrayList<>();

}
