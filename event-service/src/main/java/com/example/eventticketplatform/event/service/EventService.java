package com.example.eventticketplatform.event.service;

import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.domain.EventStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

public interface EventService {
    Event create(UUID organizerId, Event event);
    Page<Event> listForOrganizer(UUID organizerId, Pageable pageable);
    Optional<Event> getForOrganizer(UUID organizerId, UUID id);
    Event updateForOrganizer(UUID organizerId, UUID id, Event event);
    void deleteForOrganizer(UUID organizerId, UUID id);
    Page<Event> listPublished(Pageable pageable);
    Page<Event> searchPublished(String query, Pageable pageable);
    Optional<Event> getPublished(UUID id);
    Optional<Event> getById(UUID id); // internal
}
