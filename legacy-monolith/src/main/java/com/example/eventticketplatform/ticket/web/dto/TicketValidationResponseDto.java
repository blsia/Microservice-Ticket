package com.example.eventticketplatform.ticket.web.dto;

import com.example.eventticketplatform.ticket.domain.TicketValidationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketValidationResponseDto {

    private UUID ticketId;

    private TicketValidationStatus status;

}
