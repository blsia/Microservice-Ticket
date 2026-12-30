package com.example.eventticketplatform.ticket.client;

import com.example.eventticketplatform.ticket.client.dto.EventDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

@FeignClient(name = "event-service", path = "/internal/events", fallback = EventClientFallback.class)
public interface EventClient {
    @GetMapping("/{id}")
    EventDto getEventById(@PathVariable("id") UUID id);
}
