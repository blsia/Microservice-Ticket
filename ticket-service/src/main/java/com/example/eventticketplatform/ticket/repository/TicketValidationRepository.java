package com.example.eventticketplatform.ticket.repository;

import com.example.eventticketplatform.ticket.domain.TicketValidation;
import com.example.eventticketplatform.ticket.domain.TicketValidationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TicketValidationRepository extends JpaRepository<TicketValidation, UUID> {
    boolean existsByTicketIdAndStatus(UUID ticketId, TicketValidationStatus status);
}
