package com.example.eventticketplatform.ticket.service;

import com.example.eventticketplatform.ticket.domain.TicketValidationMethod;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationResponseDto;

import java.util.UUID;

public interface TicketValidationService {
    TicketValidationResponseDto validate(UUID id, TicketValidationMethod method);
}
