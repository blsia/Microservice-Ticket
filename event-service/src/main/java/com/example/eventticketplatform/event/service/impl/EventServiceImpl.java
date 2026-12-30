package com.example.eventticketplatform.event.service.impl;

import com.example.eventticketplatform.common.exception.BadRequestException;
import com.example.eventticketplatform.common.exception.NotFoundException;
import com.example.eventticketplatform.event.client.UserClient;
import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.event.repository.EventRepository;
import com.example.eventticketplatform.event.service.EventService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class EventServiceImpl implements EventService {
    private final EventRepository eventRepository;
    private final UserClient userClient;

    public EventServiceImpl(EventRepository eventRepository, UserClient userClient) {
        this.eventRepository = eventRepository;
        this.userClient = userClient;
    }

    @Override
    @Transactional
    @CacheEvict(value = {"eventById", "publishedEvents", "publishedEventSearch", "organizerEvents"}, allEntries = true)
    public Event create(UUID organizerId, Event event) {
        userClient.getUserById(organizerId);
        event.setId(null);
        event.setOrganizerId(organizerId);
        return eventRepository.save(event);
    }

    @Override
    @Cacheable(value = "organizerEvents", key = "#organizerId + ':' + #pageable.pageNumber + ':' + #pageable.pageSize + ':' + #pageable.sort")
    public Page<Event> listForOrganizer(UUID organizerId, Pageable pageable) {
        return eventRepository.findByOrganizerId(organizerId, pageable);
    }

    @Override
    public Optional<Event> getForOrganizer(UUID organizerId, UUID id) {
        return eventRepository.findByIdAndOrganizerId(id, organizerId);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "eventById", allEntries = true),
            @CacheEvict(value = {"publishedEvents", "publishedEventSearch", "organizerEvents"}, allEntries = true)
    })
    public Event updateForOrganizer(UUID organizerId, UUID id, Event event) {
        if (event.getId() == null) throw new BadRequestException("Event ID can't be null");
        if (!id.equals(event.getId())) throw new BadRequestException("Can't update the id of an event");
        Event existing = eventRepository.findByIdAndOrganizerId(id, organizerId)
                .orElseThrow(() -> new NotFoundException("Event not found: " + id));
        existing.setName(event.getName());
        existing.setStart(event.getStart());
        existing.setEnd(event.getEnd());
        existing.setVenue(event.getVenue());
        existing.setSalesStart(event.getSalesStart());
        existing.setSalesEnd(event.getSalesEnd());
        existing.setStatus(event.getStatus());
        return eventRepository.save(existing);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "eventById", allEntries = true),
            @CacheEvict(value = {"publishedEvents", "publishedEventSearch", "organizerEvents"}, allEntries = true)
    })
    public void deleteForOrganizer(UUID organizerId, UUID id) {
        eventRepository.findByIdAndOrganizerId(id, organizerId).ifPresent(eventRepository::delete);
    }

    @Override
    @Cacheable(value = "publishedEvents", key = "#pageable.pageNumber + ':' + #pageable.pageSize + ':' + #pageable.sort")
    public Page<Event> listPublished(Pageable pageable) {
        return eventRepository.findByStatus(EventStatus.PUBLISHED, pageable);
    }

    @Override
    @Cacheable(value = "publishedEventSearch", key = "(#query == null ? '' : #query.toLowerCase()) + ':' + #pageable.pageNumber + ':' + #pageable.pageSize")
    public Page<Event> searchPublished(String query, Pageable pageable) {
        return eventRepository.findByStatusAndNameContainingIgnoreCase(EventStatus.PUBLISHED, query == null ? "" : query, pageable);
    }

    @Override
    @Cacheable(value = "eventById", key = "'pub:' + #id", unless = "#result == null || #result.isEmpty()")
    public Optional<Event> getPublished(UUID id) {
        return eventRepository.findByIdAndStatus(id, EventStatus.PUBLISHED);
    }

    @Override
    @Cacheable(value = "eventById", key = "'any:' + #id", unless = "#result == null || #result.isEmpty()")
    public Optional<Event> getById(UUID id) {
        return eventRepository.findById(id);
    }
}
