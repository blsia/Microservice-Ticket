package com.example.eventticketplatform.ticket.service;

import com.example.eventticketplatform.ticket.domain.QrCode;
import com.example.eventticketplatform.ticket.domain.Ticket;

import java.util.Optional;
import java.util.UUID;

public interface QrCodeService {
    QrCode generateQrCode(Ticket ticket);
    Optional<byte[]> getQrCodeImageByTicketId(UUID ticketId);
}
