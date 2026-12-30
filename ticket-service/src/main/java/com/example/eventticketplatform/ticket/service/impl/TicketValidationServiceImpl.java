package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.ticket.domain.*;
import com.example.eventticketplatform.ticket.repository.QrCodeRepository;
import com.example.eventticketplatform.ticket.repository.TicketRepository;
import com.example.eventticketplatform.ticket.service.TicketValidationService;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationResponseDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class TicketValidationServiceImpl implements TicketValidationService {
    public TicketValidationServiceImpl(QrCodeRepository qrCodeRepository, TicketRepository ticketRepository) {
        this.qrCodeRepository = qrCodeRepository;
        this.ticketRepository = ticketRepository;
    }
    private final QrCodeRepository qrCodeRepository;
    private final TicketRepository ticketRepository;

    @Override
    @Transactional
    public TicketValidationResponseDto validate(UUID id, TicketValidationMethod method) {
        Ticket ticket = resolveTicket(id);
        TicketValidationStatus status = ticket != null ? TicketValidationStatus.VALID : TicketValidationStatus.INVALID;

        if (ticket != null) {
            TicketValidation validation = new TicketValidation();
            validation.setStatus(status);
            validation.setMethod(method);
            validation.setTicket(ticket);
            ticket.getValidations().add(validation);
            ticketRepository.save(ticket);
        }

        return TicketValidationResponseDto.builder()
                .ticketId(ticket != null ? ticket.getId() : id)
                .status(status)
                .build();
    }

    private Ticket resolveTicket(UUID id) {
        QrCode qrCode = qrCodeRepository.findById(id).orElse(null);
        if (qrCode != null && qrCode.getTicket() != null) {
            return qrCode.getTicket();
        }
        return ticketRepository.findById(id).orElse(null);
    }
}
