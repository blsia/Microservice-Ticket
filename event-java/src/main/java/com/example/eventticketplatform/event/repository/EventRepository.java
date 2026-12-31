package com.example.eventticketplatform.event.repository;

import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.domain.EventStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {
    Page<Event> findByOrganizerId(UUID organizerId, Pageable pageable);
    Optional<Event> findByIdAndOrganizerId(UUID id, UUID organizerId);
    Page<Event> findByStatus(EventStatus status, Pageable pageable);
    Optional<Event> findByIdAndStatus(UUID id, EventStatus status);
    Page<Event> findByStatusAndNameContainingIgnoreCase(EventStatus status, String name, Pageable pageable);
}
