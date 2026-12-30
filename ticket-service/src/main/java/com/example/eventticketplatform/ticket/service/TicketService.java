package com.example.eventticketplatform.ticket.service;

import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.domain.TicketType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface TicketService {
    Page<Ticket> listTickets(UUID purchaserId, Pageable pageable);
    Ticket getTicketById(UUID ticketId, UUID requesterId);
    Ticket purchaseTicket(UUID purchaserId, UUID ticketTypeId);
    TicketType createTicketType(TicketType ticketType);
    List<TicketType> listTicketTypesForEvent(UUID eventId);
}
