package com.example.eventticketplatform.ticket.web.dto;

import com.example.eventticketplatform.ticket.domain.TicketStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketDetailsDto {

    private UUID id;

    private TicketStatus status;

    private BigDecimal price;

    private String description;

    private String eventName;

    private String eventVenue;

    private LocalDateTime eventStart;

    private LocalDateTime eventEnd;

}
