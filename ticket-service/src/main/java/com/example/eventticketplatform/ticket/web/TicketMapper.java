package com.example.eventticketplatform.ticket.web;

import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.web.dto.TicketDetailsDto;
import com.example.eventticketplatform.ticket.web.dto.TicketSummaryDto;
import com.example.eventticketplatform.ticket.web.dto.TicketTypeDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface TicketMapper {

    @Mapping(target = "ticketTypeId", source = "ticketType.id")
    @Mapping(target = "ticketTypeName", source = "ticketType.name")
    @Mapping(target = "eventId", source = "ticketType.eventId")
    @Mapping(target = "status", source = "ticketStatus")
    TicketSummaryDto toSummaryDto(Ticket ticket);

    @Mapping(target = "ticketTypeId", source = "ticketType.id")
    @Mapping(target = "ticketTypeName", source = "ticketType.name")
    @Mapping(target = "eventId", source = "ticketType.eventId")
    @Mapping(target = "status", source = "ticketStatus")
    TicketDetailsDto toDto(Ticket ticket);

    TicketTypeDto toDto(TicketType ticketType);
    TicketType fromDto(TicketTypeDto dto);
}
