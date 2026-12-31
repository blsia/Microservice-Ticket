package com.example.eventticketplatform.ticket.service;

import com.example.eventticketplatform.common.exception.ForbiddenException;
import com.example.eventticketplatform.ticket.client.EventClient;
import com.example.eventticketplatform.ticket.client.dto.EventDto;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.repository.TicketTypeRepository;
import com.example.eventticketplatform.ticket.service.impl.TicketServiceImpl;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketServiceImplTest {

    private static TicketServiceImpl serviceWith(EventDto event, AtomicBoolean savedCalled) {
        EventClient eventClient = id -> event;
        TicketTypeRepository ticketTypeRepo = (TicketTypeRepository) Proxy.newProxyInstance(
                TicketTypeRepository.class.getClassLoader(),
                new Class<?>[]{TicketTypeRepository.class},
                (proxy, method, args) -> {
                    if ("save".equals(method.getName())) {
                        savedCalled.set(true);
                        return args[0];
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return new TicketServiceImpl(null, ticketTypeRepo, null, eventClient);
    }

    @Test
    void createTicketType_forbidsDifferentOrganizer() {
        UUID eventId = UUID.randomUUID();
        UUID organizerA = UUID.randomUUID();
        UUID organizerB = UUID.randomUUID();

        TicketType tt = new TicketType();
        tt.setEventId(eventId);
        tt.setName("VIP");

        AtomicBoolean saved = new AtomicBoolean(false);
        EventDto event = new EventDto(eventId, "Concert", null, null, "Hall", null, null, "PUBLISHED", organizerA);
        TicketServiceImpl ticketService = serviceWith(event, saved);

        assertThrows(ForbiddenException.class, () -> ticketService.createTicketType(tt, organizerB));
        assertFalse(saved.get());
    }

    @Test
    void createTicketType_allowsEventOwner() {
        UUID eventId = UUID.randomUUID();
        UUID organizerA = UUID.randomUUID();

        TicketType tt = new TicketType();
        tt.setEventId(eventId);
        tt.setName("VIP");

        AtomicBoolean saved = new AtomicBoolean(false);
        EventDto event = new EventDto(eventId, "Concert", null, null, "Hall", null, null, "PUBLISHED", organizerA);
        TicketServiceImpl ticketService = serviceWith(event, saved);

        TicketType result = ticketService.createTicketType(tt, organizerA);
        assertEquals("VIP", result.getName());
        assertTrue(saved.get());
    }
}
