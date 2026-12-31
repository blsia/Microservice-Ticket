package com.example.eventticketplatform.ticket.repository;

import com.example.eventticketplatform.ticket.domain.QrCode;
import com.example.eventticketplatform.ticket.domain.QrCodeStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface QrCodeRepository extends JpaRepository<QrCode, UUID> {
    Optional<QrCode> findByTicketIdAndStatus(UUID ticketId, QrCodeStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from QrCode q where q.id = :id")
    Optional<QrCode> findByIdForUpdate(@Param("id") UUID id);
}
