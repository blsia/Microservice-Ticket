package com.example.eventticketplatform.event.web;

import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.service.EventService;
import com.example.eventticketplatform.event.web.dto.CreateEventRequestDto;
import com.example.eventticketplatform.event.web.dto.EventDto;
import com.example.eventticketplatform.event.web.dto.UpdateEventRequestDto;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events")
public class EventController {
    public EventController(EventService eventService, EventMapper eventMapper) {
        this.eventService = eventService;
        this.eventMapper = eventMapper;
    }
    private final EventService eventService;
    private final EventMapper eventMapper;

    @PostMapping
    public ResponseEntity<EventDto> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateEventRequestDto dto) {
        UUID userId = UUID.fromString(jwt.getSubject());
        Event created = eventService.create(userId, eventMapper.fromCreate(dto));
        return new ResponseEntity<>(eventMapper.toDto(created), HttpStatus.CREATED);
    }

    @GetMapping
    public ResponseEntity<Page<EventDto>> list(@AuthenticationPrincipal Jwt jwt, Pageable pageable) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(eventService.listForOrganizer(userId, pageable).map(eventMapper::toDto));
    }

    @GetMapping("/{eventId}")
    public ResponseEntity<EventDto> get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID eventId) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return eventService.getForOrganizer(userId, eventId)
                .map(eventMapper::toDto).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{eventId}")
    public ResponseEntity<EventDto> update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID eventId,
                                            @Valid @RequestBody UpdateEventRequestDto dto) {
        UUID userId = UUID.fromString(jwt.getSubject());
        Event updated = eventService.updateForOrganizer(userId, eventId, eventMapper.fromUpdate(dto));
        return ResponseEntity.ok(eventMapper.toDto(updated));
    }

    @DeleteMapping("/{eventId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID eventId) {
        UUID userId = UUID.fromString(jwt.getSubject());
        eventService.deleteForOrganizer(userId, eventId);
        return ResponseEntity.noContent().build();
    }
}
