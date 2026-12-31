package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.ticket.domain.QrCode;
import com.example.eventticketplatform.ticket.domain.QrCodeStatus;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.domain.TicketStatus;
import com.example.eventticketplatform.ticket.domain.TicketValidation;
import com.example.eventticketplatform.ticket.domain.TicketValidationMethod;
import com.example.eventticketplatform.ticket.domain.TicketValidationStatus;
import com.example.eventticketplatform.ticket.repository.QrCodeRepository;
import com.example.eventticketplatform.ticket.repository.TicketValidationRepository;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationResponseDto;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketValidationServiceImplTest {

    private final QrCodeRepository qrCodeRepository = mock(QrCodeRepository.class);
    private final TicketValidationRepository ticketValidationRepository = mock(TicketValidationRepository.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final TicketValidationServiceImpl service;

    {
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        service = new TicketValidationServiceImpl(
                qrCodeRepository, ticketValidationRepository, transactionManager);
    }

    @Test
    void activeQrOnPurchasedTicketWithoutPriorValidationIsValid() {
        Ticket ticket = ticket(TicketStatus.PURCHASED);
        QrCode qr = qrCode(QrCodeStatus.ACTIVE, ticket);
        when(qrCodeRepository.findByIdForUpdate(qr.getId())).thenReturn(Optional.of(qr));

        TicketValidationResponseDto response = service.validate(qr.getId(), TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.VALID, response.getStatus());
        assertEquals(ticket.getId(), response.getTicketId());
        verify(ticketValidationRepository)
                .existsByTicketIdAndStatus(ticket.getId(), TicketValidationStatus.VALID);
        verify(ticketValidationRepository).saveAndFlush(any(TicketValidation.class));
    }

    @Test
    void cancelledTicketIsInvalid() {
        Ticket ticket = ticket(TicketStatus.CANCELLED);
        QrCode qr = qrCode(QrCodeStatus.ACTIVE, ticket);
        when(qrCodeRepository.findByIdForUpdate(qr.getId())).thenReturn(Optional.of(qr));

        TicketValidationResponseDto response = service.validate(qr.getId(), TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.INVALID, response.getStatus());
    }

    @Test
    void expiredQrCodeIsExpired() {
        Ticket ticket = ticket(TicketStatus.PURCHASED);
        QrCode qr = qrCode(QrCodeStatus.EXPIRED, ticket);
        when(qrCodeRepository.findByIdForUpdate(qr.getId())).thenReturn(Optional.of(qr));

        TicketValidationResponseDto response = service.validate(qr.getId(), TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.EXPIRED, response.getStatus());
    }

    @Test
    void duplicateScanOfAlreadyValidatedTicketIsInvalid() {
        Ticket ticket = ticket(TicketStatus.PURCHASED);
        QrCode qr = qrCode(QrCodeStatus.ACTIVE, ticket);
        when(qrCodeRepository.findByIdForUpdate(qr.getId())).thenReturn(Optional.of(qr));
        when(ticketValidationRepository.existsByTicketIdAndStatus(ticket.getId(), TicketValidationStatus.VALID))
                .thenReturn(true);

        TicketValidationResponseDto response = service.validate(qr.getId(), TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.INVALID, response.getStatus());
        verify(ticketValidationRepository)
                .existsByTicketIdAndStatus(ticket.getId(), TicketValidationStatus.VALID);
    }

    @Test
    void inMemoryValidationHistoryIsNotUsedAsDuplicateGate() {
        Ticket ticket = ticket(TicketStatus.PURCHASED);
        TicketValidation staleValidation = new TicketValidation();
        staleValidation.setStatus(TicketValidationStatus.VALID);
        ticket.getValidations().add(staleValidation);
        QrCode qr = qrCode(QrCodeStatus.ACTIVE, ticket);
        when(qrCodeRepository.findByIdForUpdate(qr.getId())).thenReturn(Optional.of(qr));
        when(ticketValidationRepository.existsByTicketIdAndStatus(ticket.getId(), TicketValidationStatus.VALID))
                .thenReturn(false);

        TicketValidationResponseDto response = service.validate(qr.getId(), TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.VALID, response.getStatus());
        verify(ticketValidationRepository)
                .existsByTicketIdAndStatus(ticket.getId(), TicketValidationStatus.VALID);
    }

    @Test
    void validationDoesNotLoadTicketValidationCollection() {
        Ticket ticket = new Ticket() {
            @Override
            public java.util.List<TicketValidation> getValidations() {
                throw new AssertionError("validation history should not be loaded");
            }
        };
        ticket.setId(UUID.randomUUID());
        ticket.setTicketStatus(TicketStatus.PURCHASED);
        QrCode qr = qrCode(QrCodeStatus.ACTIVE, ticket);
        when(qrCodeRepository.findByIdForUpdate(qr.getId())).thenReturn(Optional.of(qr));

        TicketValidationResponseDto response = service.validate(qr.getId(), TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.VALID, response.getStatus());
    }

    @Test
    void rawTicketIdIsNotAcceptedAsQrCode() {
        UUID rawTicketId = UUID.randomUUID();
        when(qrCodeRepository.findByIdForUpdate(rawTicketId)).thenReturn(Optional.empty());

        TicketValidationResponseDto response = service.validate(rawTicketId, TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.INVALID, response.getStatus());
        assertEquals(rawTicketId, response.getTicketId());
        verify(ticketValidationRepository, never()).saveAndFlush(any(TicketValidation.class));
    }

    @Test
    void unknownIdIsInvalidAndNotRecorded() {
        UUID unknownId = UUID.randomUUID();
        when(qrCodeRepository.findByIdForUpdate(unknownId)).thenReturn(Optional.empty());

        TicketValidationResponseDto response = service.validate(unknownId, TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.INVALID, response.getStatus());
        assertEquals(unknownId, response.getTicketId());
        verify(ticketValidationRepository, never()).saveAndFlush(any(TicketValidation.class));
    }

    private static Ticket ticket(TicketStatus status) {
        Ticket ticket = new Ticket();
        ticket.setId(UUID.randomUUID());
        ticket.setTicketStatus(status);
        return ticket;
    }

    private static QrCode qrCode(QrCodeStatus status, Ticket ticket) {
        QrCode qrCode = new QrCode();
        qrCode.setId(UUID.randomUUID());
        qrCode.setStatus(status);
        qrCode.setTicket(ticket);
        return qrCode;
    }
}
