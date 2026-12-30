package com.example.eventticketplatform.event.service.impl;

import com.example.eventticketplatform.common.exception.EventNotFoundException;
import com.example.eventticketplatform.common.exception.EventUpdateException;
import com.example.eventticketplatform.common.exception.TicketTypeNotFoundException;
import com.example.eventticketplatform.common.exception.UserNotFoundException;
import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.event.repository.EventRepository;
import com.example.eventticketplatform.event.service.EventService;
import com.example.eventticketplatform.ticket.domain.CreateEventRequest;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.domain.UpdateEventRequest;
import com.example.eventticketplatform.ticket.domain.UpdateTicketTypesRequest;
import com.example.eventticketplatform.user.domain.User;
import com.example.eventticketplatform.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventServiceImpl implements EventService {

    private final UserRepository userRepository;
    private final EventRepository eventRepository;


    public Event createEvents(UUID organizerId, CreateEventRequest event) {
        User organizer = userRepository.findById(organizerId).orElseThrow(() ->
                new UserNotFoundException(
                        String.format("User with Id '%s' not found", organizerId))
        );

        List<TicketType> ticketTypeToCreate = event.getTicketTypes().stream()
                .map(source -> {
                    TicketType target = new TicketType();
                    target.setName(source.getName());
                    target.setPrice(source.getPrice().setScale(2, RoundingMode.HALF_UP));
                    target.setDescription(source.getDescription());
                    target.setTotalAvailable(source.getTotalAvailable());
                    return target;
                })
                .toList();

        Event eventToCreate = new Event();
        eventToCreate.setName(event.getName());
        eventToCreate.setStart(event.getStart());
        eventToCreate.setEnd(event.getEnd());
        eventToCreate.setVenue(event.getVenue());
        eventToCreate.setSalesStart(event.getSalesStart());
        eventToCreate.setSalesEnd(event.getSalesEnd());
        eventToCreate.setStatus(event.getStatus());
        eventToCreate.setOrganizer(organizer);
        eventToCreate.setTicketTypes(ticketTypeToCreate);
        ticketTypeToCreate.forEach(ticketType -> ticketType.setEvent(eventToCreate));

        return eventRepository.save(eventToCreate);
    }

    @Override
    public Page<Event> listEventsForOrganizer(UUID organizerId, Pageable pageable) {
        return eventRepository.findByOrganizerId(organizerId, pageable);
    }

    @Override
    public Optional<Event> getEventForOrganizer(UUID organizerId, UUID id) {
        return eventRepository.findByIdAndOrganizerId(id,organizerId);
    }

    @Override
    @Transactional
    public Event updateEventForOrganizer(UUID organizerId, UUID id, UpdateEventRequest event) {
        if (null == event.getId()) {
            throw new EventUpdateException("Event ID Can't be null");
        }

        if (!id.equals(event.getId())) {
            throw new EventUpdateException("Can't update the id of an event");
        }

        Event existingEvent = eventRepository
                .findByIdAndOrganizerId(id, organizerId)
                .orElseThrow
                        (() -> new EventNotFoundException(
                                String.format("Event with id '%s' is not exists", id))
                        );

        existingEvent.setName(event.getName());
        existingEvent.setStart(event.getStart());
        existingEvent.setEnd(event.getEnd());
        existingEvent.setVenue(event.getVenue());
        existingEvent.setSalesStart(event.getSalesStart());
        existingEvent.setSalesEnd(event.getSalesEnd());
        existingEvent.setStatus(event.getStatus());

        List<UpdateTicketTypesRequest> requestedTicketTypes = event.getTicketTypes() == null
                ? List.of()
                : event.getTicketTypes();

        Set<UUID> requestTicketTypeIds = requestedTicketTypes.stream()
                .map(UpdateTicketTypesRequest::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        existingEvent.getTicketTypes().removeIf(existingTicketType ->
                !requestTicketTypeIds.contains(existingTicketType.getId())
        );

        Map<UUID, TicketType> existingTicketTypesIndex = existingEvent.getTicketTypes().stream()
                .collect(Collectors.toMap(TicketType::getId, Function.identity()));

        for (UpdateTicketTypesRequest ticketType : requestedTicketTypes) {
            if (null == ticketType.getId()) {
                TicketType target = new TicketType();
                applyTicketTypeFields(target, ticketType);
                target.setEvent(existingEvent);
                existingEvent.getTicketTypes().add(target);
            } else if (existingTicketTypesIndex.containsKey(ticketType.getId())) {
                TicketType existingTicketType = existingTicketTypesIndex.get(ticketType.getId());
                applyTicketTypeFields(existingTicketType, ticketType);
            } else {
                throw new TicketTypeNotFoundException(String.format(
                        "Ticket type with id '%s' is not exist", ticketType.getId()
                ));
            }
        }
        return eventRepository.save(existingEvent);
    }

    @Override
    @Transactional
    public void deleteEventForOrganizer(UUID organizerId, UUID id) {
        getEventForOrganizer(organizerId, id).ifPresent(eventRepository::delete);
    }

    @Override
    public Page<Event> ListPublishedEvents(Pageable pageable) {
        return eventRepository.findByStatus(EventStatus.PUBLISHED, pageable);
    }

    @Override
    public Page<Event> searchPublishedEvents(String query, Pageable pageable) {
       return  eventRepository.searchEvents(query, pageable);
    }

    @Override
    public Optional<Event> getPublishedEvents(UUID id) {
        return eventRepository.findByIdAndStatus(id , EventStatus.PUBLISHED);
    }

    private void applyTicketTypeFields(TicketType target, UpdateTicketTypesRequest source) {
        target.setName(source.getName());
        if (source.getPrice() != null) {
            target.setPrice(source.getPrice().setScale(2, RoundingMode.HALF_UP));
        }
        target.setDescription(source.getDescription());
        target.setTotalAvailable(source.getTotalAvailable());
    }
}
