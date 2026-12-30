package com.example.eventticketplatform.event.web;

import com.example.eventticketplatform.event.web.EventMapper;
import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.domain.dtos.GetPublishedEventDetailsResponseDto;
import com.example.eventticketplatform.event.domain.dtos.ListPublishedEventResponseDTo;
import com.example.eventticketplatform.event.service.EventService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping(path = "/api/v1/published-events")
@RequiredArgsConstructor
public class PublishedEventController {

    private final EventService eventService;
    private final EventMapper eventMapper;

    @GetMapping
    public ResponseEntity<Page<ListPublishedEventResponseDTo>> listPublishedEvent(
            @RequestParam(required = false) String q,
            Pageable pageable) {

        Page<Event> events;

        if (null != q && !q.trim().isEmpty() ) {
            events = eventService.searchPublishedEvents(q, pageable);
        }else {
            events = eventService.ListPublishedEvents(pageable);
        }

        return ResponseEntity.ok(
                events.map
                (eventMapper::toListPublishedEventDto)
        );

    }
    @GetMapping(path = "/{eventId}")
    public ResponseEntity<GetPublishedEventDetailsResponseDto> getPublishedEventDetail(
            @PathVariable UUID eventId
    ) {
        return eventService.getPublishedEvents(eventId)
                .map(eventMapper::toGetPublishedEventDetailsResponseDto)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

}
