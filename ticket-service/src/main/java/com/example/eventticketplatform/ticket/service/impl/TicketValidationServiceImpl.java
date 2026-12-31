package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.ticket.domain.*;
import com.example.eventticketplatform.ticket.repository.QrCodeRepository;
import com.example.eventticketplatform.ticket.repository.TicketValidationRepository;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationResponseDto;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.UUID;

@Service
public class TicketValidationServiceImpl {
    private final QrCodeRepository qrCodeRepository;
    private final TicketValidationRepository ticketValidationRepository;
    private final TransactionTemplate transactionTemplate;

    public TicketValidationServiceImpl(QrCodeRepository qrCodeRepository,
                                       TicketValidationRepository ticketValidationRepository,
                                       PlatformTransactionManager transactionManager) {
        this.qrCodeRepository = qrCodeRepository;
        this.ticketValidationRepository = ticketValidationRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public TicketValidationResponseDto validate(UUID id, TicketValidationMethod method) {
        return transactionTemplate.execute(status -> validateInTransaction(status, id, method));
    }

    private TicketValidationResponseDto validateInTransaction(TransactionStatus txStatus, UUID id,
                                                              TicketValidationMethod method) {
        QrCode qrCode = qrCodeRepository.findByIdForUpdate(id).orElse(null);
        Ticket ticket = (qrCode != null && qrCode.getTicket() != null) ? qrCode.getTicket() : null;

        TicketValidationStatus status = ticket == null
                ? TicketValidationStatus.INVALID
                : evaluateStatus(qrCode, ticket);

        if (ticket != null) {
            TicketValidation validation = new TicketValidation();
            validation.setStatus(status);
            validation.setMethod(method);
            validation.setTicket(ticket);
            try {
                ticketValidationRepository.saveAndFlush(validation);
            } catch (DataIntegrityViolationException e) {
                if (!isUniqueViolation(e)) {
                    throw e;
                }
                txStatus.setRollbackOnly();
                return new TicketValidationResponseDto(ticket.getId(), TicketValidationStatus.INVALID);
            }
        }

        return new TicketValidationResponseDto(ticket != null ? ticket.getId() : id, status);
    }

    private TicketValidationStatus evaluateStatus(QrCode qrCode, Ticket ticket) {
        if (qrCode.getStatus() != QrCodeStatus.ACTIVE) {
            return TicketValidationStatus.EXPIRED;
        }
        if (ticket.getTicketStatus() != TicketStatus.PURCHASED) {
            return TicketValidationStatus.INVALID;
        }
        if (ticketValidationRepository.existsByTicketIdAndStatus(
                ticket.getId(), TicketValidationStatus.VALID)) {
            return TicketValidationStatus.INVALID;
        }
        return TicketValidationStatus.VALID;
    }

    private boolean isUniqueViolation(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException && "23505".equals(sqlException.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
