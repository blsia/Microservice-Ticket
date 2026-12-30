package com.example.eventticketplatform.event.web;

import com.example.eventticketplatform.event.service.EventService;
import com.example.eventticketplatform.event.web.dto.EventDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Internal endpoint for other services (ticket-service) to validate event existence/status.
 * Not exposed via gateway routes.
 */
@RestController
@RequestMapping("/internal/events")
public class InternalEventController {
    public InternalEventController(EventService eventService, EventMapper eventMapper) {
        this.eventService = eventService;
        this.eventMapper = eventMapper;
    }
    private final EventService eventService;
    private final EventMapper eventMapper;

    @GetMapping("/{id}")
    public ResponseEntity<EventDto> getById(@PathVariable UUID id) {
        return eventService.getById(id).map(eventMapper::toDto).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
