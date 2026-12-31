package com.example.eventticketplatform.ticket.repository;

import com.example.eventticketplatform.ticket.domain.TicketType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface TicketTypeRepository extends JpaRepository<TicketType, UUID> {
    List<TicketType> findByEventId(UUID eventId);

    @Modifying
    @Query("update TicketType t set t.totalAvailable = t.totalAvailable - 1 where t.id = :id and t.totalAvailable > 0")
    int decrementAvailable(@Param("id") UUID id);
}
