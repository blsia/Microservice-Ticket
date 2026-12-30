package com.example.eventticketplatform.ticket.service;

import com.example.eventticketplatform.ticket.domain.Ticket;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface TicketService {

    Page<Ticket> listTickets(UUID purchaserId, Pageable pageable);

    Ticket getTicketById(UUID ticketId);

}
