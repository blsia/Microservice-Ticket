package com.example.eventticketplatform.event.web;

import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.event.domain.dtos.UpdateEventRequestDto;
import com.example.eventticketplatform.ticket.domain.UpdateEventRequest;
import com.example.eventticketplatform.ticket.domain.UpdateTicketTypesRequest;
import com.example.eventticketplatform.ticket.web.dto.UpdateTicketTypesRequestDto;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EventMapperUpdateTest {

    private final EventMapper eventMapper = Mappers.getMapper(EventMapper.class);

    @Test
    void mapsUpdateEventRequestDtoIncludingTicketTypes() {
        UUID eventId = UUID.randomUUID();
        UUID ticketTypeId = UUID.randomUUID();
        LocalDateTime start = LocalDateTime.of(2027, 2, 1, 10, 0);
        LocalDateTime end = LocalDateTime.of(2027, 2, 1, 18, 0);
        LocalDateTime salesStart = LocalDateTime.of(2027, 1, 1, 9, 0);
        LocalDateTime salesEnd = LocalDateTime.of(2027, 1, 31, 23, 59);

        UpdateTicketTypesRequestDto existingTicketTypeDto = new UpdateTicketTypesRequestDto();
        existingTicketTypeDto.setId(ticketTypeId);
        existingTicketTypeDto.setName("VIP");
        existingTicketTypeDto.setPrice(new BigDecimal("150000.00"));
        existingTicketTypeDto.setDescription("VIP seat");
        existingTicketTypeDto.setTotalAvailable(20);

        UpdateTicketTypesRequestDto newTicketTypeDto = new UpdateTicketTypesRequestDto();
        newTicketTypeDto.setName("Regular");
        newTicketTypeDto.setPrice(new BigDecimal("75000.00"));
        newTicketTypeDto.setDescription("Regular seat");
        newTicketTypeDto.setTotalAvailable(100);

        UpdateEventRequestDto requestDto = new UpdateEventRequestDto();
        requestDto.setId(eventId);
        requestDto.setName("Updated event");
        requestDto.setStart(start);
        requestDto.setEnd(end);
        requestDto.setVenue("Updated venue");
        requestDto.setSalesStart(salesStart);
        requestDto.setSalesEnd(salesEnd);
        requestDto.setStatus(EventStatus.PUBLISHED);
        requestDto.setTicketTypes(List.of(existingTicketTypeDto, newTicketTypeDto));

        UpdateEventRequest request = eventMapper.fromDto(requestDto);

        assertEquals(eventId, request.getId());
        assertEquals("Updated event", request.getName());
        assertEquals(start, request.getStart());
        assertEquals(end, request.getEnd());
        assertEquals("Updated venue", request.getVenue());
        assertEquals(salesStart, request.getSalesStart());
        assertEquals(salesEnd, request.getSalesEnd());
        assertEquals(EventStatus.PUBLISHED, request.getStatus());
        assertNull(request.getOrganizer());
        assertEquals(2, request.getTicketTypes().size());

        UpdateTicketTypesRequest mappedExisting = request.getTicketTypes().get(0);
        assertEquals(ticketTypeId, mappedExisting.getId());
        assertEquals("VIP", mappedExisting.getName());
        assertEquals(new BigDecimal("150000.00"), mappedExisting.getPrice());
        assertEquals("VIP seat", mappedExisting.getDescription());
        assertEquals(20, mappedExisting.getTotalAvailable());

        UpdateTicketTypesRequest mappedNew = request.getTicketTypes().get(1);
        assertNull(mappedNew.getId());
        assertEquals("Regular", mappedNew.getName());
        assertEquals(new BigDecimal("75000.00"), mappedNew.getPrice());
        assertEquals("Regular seat", mappedNew.getDescription());
        assertEquals(100, mappedNew.getTotalAvailable());
    }
}
