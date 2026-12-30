package com.example.eventticketplatform.ticket.client;

import com.example.eventticketplatform.ticket.client.dto.EventDto;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class EventClientFallback implements EventClient {
    @Override
    public EventDto getEventById(UUID id) {
        // Fallback: return null to signal unavailable; service will decide policy.
        return null;
    }
}
