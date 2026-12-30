package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.common.exception.BadRequestException;
import com.example.eventticketplatform.common.exception.NotFoundException;
import com.example.eventticketplatform.ticket.client.EventClient;
import com.example.eventticketplatform.ticket.client.dto.EventDto;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.domain.TicketStatus;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.repository.TicketRepository;
import com.example.eventticketplatform.ticket.repository.TicketTypeRepository;
import com.example.eventticketplatform.ticket.service.QrCodeService;
import com.example.eventticketplatform.ticket.service.TicketService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class TicketServiceImpl implements TicketService {
    public TicketServiceImpl(TicketRepository ticketRepository, TicketTypeRepository ticketTypeRepository, QrCodeService qrCodeService, EventClient eventClient) {
        this.ticketRepository = ticketRepository;
        this.ticketTypeRepository = ticketTypeRepository;
        this.qrCodeService = qrCodeService;
        this.eventClient = eventClient;
    }
    private final TicketRepository ticketRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final QrCodeService qrCodeService;
    private final EventClient eventClient;

    @Override
    public Page<Ticket> listTickets(UUID purchaserId, Pageable pageable) {
        return ticketRepository.findByPurchaserId(purchaserId, pageable);
    }

    @Override
    public Ticket getTicketById(UUID ticketId, UUID requesterId) {
        // Enforce ownership; staff validation uses separate validation endpoint.
        return ticketRepository.findByIdAndPurchaserId(ticketId, requesterId)
                .orElseThrow(() -> new NotFoundException("Ticket not found: " + ticketId));
    }

    @Override
    @Transactional
    public Ticket purchaseTicket(UUID purchaserId, UUID ticketTypeId) {
        TicketType type = ticketTypeRepository.findById(ticketTypeId)
                .orElseThrow(() -> new NotFoundException("Ticket type not found: " + ticketTypeId));

        // Sync inter-service check: event must exist and be PUBLISHED
        EventDto event = eventClient.getEventById(type.getEventId());
        if (event == null) {
            throw new BadRequestException("Event service unavailable; cannot validate event. Try again.");
        }
        if (!"PUBLISHED".equals(event.status())) {
            throw new BadRequestException("Event is not open for ticket purchase");
        }

        if (type.getTotalAvailable() != null) {
            if (type.getTotalAvailable() <= 0) {
                throw new BadRequestException("Tickets sold out");
            }
            type.setTotalAvailable(type.getTotalAvailable() - 1);
            ticketTypeRepository.save(type);
        }

        Ticket ticket = new Ticket();
        ticket.setTicketStatus(TicketStatus.PURCHASED);
        ticket.setTicketType(type);
        ticket.setPurchaserId(purchaserId);
        Ticket saved = ticketRepository.saveAndFlush(ticket);
        qrCodeService.generateQrCode(saved); // generate QR on purchase
        return saved;
    }

    @Override
    @Transactional
    public TicketType createTicketType(TicketType ticketType) {
        EventDto event = eventClient.getEventById(ticketType.getEventId());
        if (event == null) {
            throw new BadRequestException("Event not found or event-service unavailable");
        }
        return ticketTypeRepository.save(ticketType);
    }

    @Override
    public List<TicketType> listTicketTypesForEvent(UUID eventId) {
        return ticketTypeRepository.findByEventId(eventId);
    }
}
