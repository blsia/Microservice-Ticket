package com.example.eventticketplatform.ticket.repository;

import com.example.eventticketplatform.ticket.domain.Ticket;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, UUID> {

    Optional<Ticket> findById(UUID id);

    Page<Ticket> findByPurchaserId(UUID purchaserId, Pageable pageable);

}
