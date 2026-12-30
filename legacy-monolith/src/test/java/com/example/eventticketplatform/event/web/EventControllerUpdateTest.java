package com.example.eventticketplatform.event.web;

import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.domain.EventStatus;
import com.example.eventticketplatform.event.service.EventService;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.domain.UpdateEventRequest;
import com.example.eventticketplatform.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class EventControllerUpdateTest {

    @TestConfiguration
    static class TestConfig {
        @Bean
        JwtDecoder jwtDecoder() {
            return mock(JwtDecoder.class);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventService eventService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void updateEventMapsRequestAndReturnsUpdatedEvent() throws Exception {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        when(userRepository.existsById(organizerId)).thenReturn(true);
        UUID ticketTypeId = UUID.randomUUID();
        LocalDateTime start = LocalDateTime.of(2027, 3, 1, 9, 0);

        TicketType ticketType = new TicketType();
        ticketType.setId(ticketTypeId);
        ticketType.setName("VIP");
        ticketType.setPrice(new BigDecimal("100000.00"));
        ticketType.setDescription("VIP seat");
        ticketType.setTotalAvailable(10);

        Event updatedEvent = new Event();
        updatedEvent.setId(eventId);
        updatedEvent.setName("Updated event");
        updatedEvent.setStart(start);
        updatedEvent.setVenue("Updated venue");
        updatedEvent.setStatus(EventStatus.PUBLISHED);
        updatedEvent.setTicketTypes(new ArrayList<>(List.of(ticketType)));

        when(eventService.updateEventForOrganizer(eq(organizerId), eq(eventId), any(UpdateEventRequest.class)))
                .thenReturn(updatedEvent);

        String body = """
                {
                  "id": "%s",
                  "name": "Updated event",
                  "start": "2027-03-01T09:00:00",
                  "venue": "Updated venue",
                  "status": "PUBLISHED",
                  "ticketTypes": [
                    {
                      "id": "%s",
                      "name": "VIP",
                      "price": 100000.00,
                      "description": "VIP seat",
                      "totalAvailable": 10
                    }
                  ]
                }
                """.formatted(eventId, ticketTypeId);

        mockMvc.perform(put("/api/v1/events/{eventId}", eventId)
                        .with(jwt().jwt(jwt -> jwt.subject(organizerId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventId.toString()))
                .andExpect(jsonPath("$.name").value("Updated event"))
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.ticketTypes[0].id").value(ticketTypeId.toString()));

        ArgumentCaptor<UpdateEventRequest> captor = ArgumentCaptor.forClass(UpdateEventRequest.class);
        verify(eventService).updateEventForOrganizer(eq(organizerId), eq(eventId), captor.capture());
        UpdateEventRequest mapped = captor.getValue();
        assertEquals(eventId, mapped.getId());
        assertEquals("Updated event", mapped.getName());
        assertEquals(start, mapped.getStart());
        assertEquals(EventStatus.PUBLISHED, mapped.getStatus());
        assertEquals(1, mapped.getTicketTypes().size());
        assertEquals(ticketTypeId, mapped.getTicketTypes().getFirst().getId());
        assertEquals("VIP", mapped.getTicketTypes().getFirst().getName());
    }
}
