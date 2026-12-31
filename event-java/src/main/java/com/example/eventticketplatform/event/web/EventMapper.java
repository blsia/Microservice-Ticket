package com.example.eventticketplatform.event.web;

import com.example.eventticketplatform.event.domain.Event;
import com.example.eventticketplatform.event.web.dto.CreateEventRequestDto;
import com.example.eventticketplatform.event.web.dto.EventDto;
import com.example.eventticketplatform.event.web.dto.UpdateEventRequestDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface EventMapper {
    EventDto toDto(Event event);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "organizerId", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Event fromCreate(CreateEventRequestDto dto);

    @Mapping(target = "organizerId", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Event fromUpdate(UpdateEventRequestDto dto);
}
