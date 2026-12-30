package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.common.exception.TicketNotFoundException;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.repository.TicketRepository;
import com.example.eventticketplatform.ticket.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TicketServiceImpl implements TicketService {

    private final TicketRepository ticketRepository;

    @Override
    public Page<Ticket> listTickets(UUID purchaserId, Pageable pageable) {
        return ticketRepository.findByPurchaserId(purchaserId, pageable);
    }

    @Override
    public Ticket getTicketById(UUID ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> new TicketNotFoundException(
                        String.format("Ticket with id '%s' not found", ticketId))
                );
    }

}
