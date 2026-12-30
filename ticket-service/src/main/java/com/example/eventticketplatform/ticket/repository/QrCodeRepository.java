package com.example.eventticketplatform.ticket.repository;

import com.example.eventticketplatform.ticket.domain.QrCode;
import com.example.eventticketplatform.ticket.domain.QrCodeStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface QrCodeRepository extends JpaRepository<QrCode, UUID> {
    Optional<QrCode> findByTicketIdAndStatus(UUID ticketId, QrCodeStatus status);
}
