package com.example.eventticketplatform.event.web;

import com.example.eventticketplatform.event.service.EventService;
import com.example.eventticketplatform.event.web.dto.EventDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/published-events")
public class PublishedEventController {
    public PublishedEventController(EventService eventService, EventMapper eventMapper) {
        this.eventService = eventService;
        this.eventMapper = eventMapper;
    }
    private final EventService eventService;
    private final EventMapper eventMapper;

    @GetMapping
    public ResponseEntity<Page<EventDto>> list(@RequestParam(required = false) String q, Pageable pageable) {
        Page<com.example.eventticketplatform.event.domain.Event> page = (q == null || q.isBlank())
                ? eventService.listPublished(pageable)
                : eventService.searchPublished(q, pageable);
        return ResponseEntity.ok(page.map(eventMapper::toDto));
    }

    @GetMapping("/{eventId}")
    public ResponseEntity<EventDto> get(@PathVariable UUID eventId) {
        return eventService.getPublished(eventId).map(eventMapper::toDto).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
