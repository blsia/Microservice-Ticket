package com.example.eventticketplatform.event.service.impl;

import com.example.eventticketplatform.common.exception.EventNotFoundException;
import com.example.eventticketplatform.common.exception.EventUpdateException;
import com.example.eventticketplatform.common.exception.TicketTypeNotFoundException;
import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.event.repository.EventRepository;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.domain.UpdateEventRequest;
import com.example.eventticketplatform.ticket.domain.UpdateTicketTypesRequest;
import com.example.eventticketplatform.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventServiceImplUpdateTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private EventRepository eventRepository;

    @InjectMocks
    private EventServiceImpl eventService;

    @Test
    void updatesEventFieldsAndSaves() {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        Event existingEvent = new Event();
        existingEvent.setId(eventId);
        existingEvent.setName("Old name");
        existingEvent.setVenue("Old venue");
        existingEvent.setStatus(EventStatus.DRAFT);

        UpdateEventRequest request = new UpdateEventRequest();
        request.setId(eventId);
        request.setName("New name");
        request.setVenue("New venue");
        request.setStatus(EventStatus.PUBLISHED);
        LocalDateTime start = LocalDateTime.of(2027, 1, 10, 9, 0);
        LocalDateTime end = LocalDateTime.of(2027, 1, 10, 17, 0);
        request.setStart(start);
        request.setEnd(end);

        when(eventRepository.findByIdAndOrganizerId(eventId, organizerId))
                .thenReturn(Optional.of(existingEvent));
        when(eventRepository.save(existingEvent)).thenReturn(existingEvent);

        Event result = eventService.updateEventForOrganizer(organizerId, eventId, request);

        assertSame(existingEvent, result);
        assertEquals("New name", result.getName());
        assertEquals("New venue", result.getVenue());
        assertEquals(EventStatus.PUBLISHED, result.getStatus());
        assertEquals(start, result.getStart());
        assertEquals(end, result.getEnd());
        verify(eventRepository).save(existingEvent);
    }

    @Test
    void rejectsMissingEventId() {
        UUID eventId = UUID.randomUUID();
        UpdateEventRequest request = new UpdateEventRequest();
        request.setName("New name");

        EventUpdateException exception = assertThrows(EventUpdateException.class,
                () -> eventService.updateEventForOrganizer(UUID.randomUUID(), eventId, request));

        assertEquals("Event ID Can't be null", exception.getMessage());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void rejectsMismatchedEventId() {
        UUID eventId = UUID.randomUUID();
        UpdateEventRequest request = new UpdateEventRequest();
        request.setId(UUID.randomUUID());

        EventUpdateException exception = assertThrows(EventUpdateException.class,
                () -> eventService.updateEventForOrganizer(UUID.randomUUID(), eventId, request));

        assertEquals("Can't update the id of an event", exception.getMessage());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void throwsWhenEventNotFoundForOrganizer() {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UpdateEventRequest request = new UpdateEventRequest();
        request.setId(eventId);

        when(eventRepository.findByIdAndOrganizerId(eventId, organizerId))
                .thenReturn(Optional.empty());

        assertThrows(EventNotFoundException.class,
                () -> eventService.updateEventForOrganizer(organizerId, eventId, request));
        verify(eventRepository, never()).save(any());
    }

    @Test
    void updatesExistingTicketTypeAddsNewAndRemovesMissing() {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID keptTicketTypeId = UUID.randomUUID();
        UUID removedTicketTypeId = UUID.randomUUID();

        TicketType keptTicketType = new TicketType();
        keptTicketType.setId(keptTicketTypeId);
        keptTicketType.setName("Old ticket");
        keptTicketType.setPrice(new BigDecimal("10.00"));

        TicketType removedTicketType = new TicketType();
        removedTicketType.setId(removedTicketTypeId);
        removedTicketType.setName("Removed ticket");

        List<TicketType> ticketTypes = new ArrayList<>();
        ticketTypes.add(keptTicketType);
        ticketTypes.add(removedTicketType);

        Event existingEvent = new Event();
        existingEvent.setId(eventId);
        existingEvent.setTicketTypes(ticketTypes);

        UpdateTicketTypesRequest updateRequest = new UpdateTicketTypesRequest();
        updateRequest.setId(keptTicketTypeId);
        updateRequest.setName("Updated ticket");
        updateRequest.setPrice(new BigDecimal("25.555"));
        updateRequest.setDescription("Updated description");
        updateRequest.setTotalAvailable(50);

        UpdateTicketTypesRequest createRequest = new UpdateTicketTypesRequest();
        createRequest.setName("New ticket");
        createRequest.setPrice(new BigDecimal("15"));
        createRequest.setDescription("New description");
        createRequest.setTotalAvailable(100);

        UpdateEventRequest request = new UpdateEventRequest();
        request.setId(eventId);
        request.setName("Event");
        request.setVenue("Venue");
        request.setStatus(EventStatus.PUBLISHED);
        request.setTicketTypes(List.of(updateRequest, createRequest));

        when(eventRepository.findByIdAndOrganizerId(eventId, organizerId))
                .thenReturn(Optional.of(existingEvent));
        when(eventRepository.save(existingEvent)).thenReturn(existingEvent);

        Event result = eventService.updateEventForOrganizer(organizerId, eventId, request);

        assertEquals(2, result.getTicketTypes().size());
        assertTrue(result.getTicketTypes().stream()
                .noneMatch(ticketType -> removedTicketTypeId.equals(ticketType.getId())));
        assertEquals("Updated ticket", keptTicketType.getName());
        assertEquals(new BigDecimal("25.56"), keptTicketType.getPrice());
        assertEquals("Updated description", keptTicketType.getDescription());
        assertEquals(50, keptTicketType.getTotalAvailable());

        TicketType createdTicketType = result.getTicketTypes().stream()
                .filter(ticketType -> ticketType.getId() == null)
                .findFirst()
                .orElseThrow();
        assertEquals("New ticket", createdTicketType.getName());
        assertEquals(new BigDecimal("15.00"), createdTicketType.getPrice());
        assertEquals("New description", createdTicketType.getDescription());
        assertEquals(100, createdTicketType.getTotalAvailable());
        assertSame(existingEvent, createdTicketType.getEvent());
        verify(eventRepository).save(existingEvent);
    }

    @Test
    void throwsWhenRequestedTicketTypeDoesNotExistOnEvent() {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        Event existingEvent = new Event();
        existingEvent.setId(eventId);
        existingEvent.setTicketTypes(new ArrayList<>());

        UpdateTicketTypesRequest updateRequest = new UpdateTicketTypesRequest();
        updateRequest.setId(UUID.randomUUID());
        updateRequest.setName("Unknown ticket");

        UpdateEventRequest request = new UpdateEventRequest();
        request.setId(eventId);
        request.setTicketTypes(List.of(updateRequest));

        when(eventRepository.findByIdAndOrganizerId(eventId, organizerId))
                .thenReturn(Optional.of(existingEvent));

        TicketTypeNotFoundException exception = assertThrows(TicketTypeNotFoundException.class,
                () -> eventService.updateEventForOrganizer(organizerId, eventId, request));

        assertNotNull(exception.getMessage());
        verify(eventRepository, never()).save(any());
    }
}
