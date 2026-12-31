package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.common.exception.BadRequestException;
import com.example.eventticketplatform.ticket.client.EventClient;
import com.example.eventticketplatform.ticket.client.dto.EventDto;
import com.example.eventticketplatform.ticket.domain.QrCode;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.domain.TicketType;
import com.example.eventticketplatform.ticket.repository.QrCodeRepository;
import com.example.eventticketplatform.ticket.repository.TicketRepository;
import com.example.eventticketplatform.ticket.repository.TicketTypeRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketPurchaseConcurrencyTest {

    @Test
    void twoConcurrentPurchasesSellOnlyOneTicketWhenAvailabilityIsOne() throws Exception {
        TicketRepository ticketRepository = mock(TicketRepository.class);
        TicketTypeRepository ticketTypeRepository = mock(TicketTypeRepository.class);
        QrCodeRepository qrCodeRepository = mock(QrCodeRepository.class);
        QrCodeServiceImpl qrCodeService = new QrCodeServiceImpl(qrCodeRepository);
        EventClient eventClient = mock(EventClient.class);

        UUID ticketTypeId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        EventDto event = new EventDto(eventId, "Concert", LocalDateTime.now(), null, "Hall",
                null, null, "PUBLISHED", UUID.randomUUID());
        when(eventClient.getEventById(eventId)).thenReturn(event);

        // Return a fresh entity on every read, like two DB sessions would.
        when(ticketTypeRepository.findById(ticketTypeId)).thenAnswer(invocation -> {
            TicketType type = new TicketType();
            type.setId(ticketTypeId);
            type.setEventId(eventId);
            type.setTotalAvailable(1);
            return Optional.of(type);
        });

        AtomicInteger available = new AtomicInteger(1);
        when(ticketTypeRepository.decrementAvailable(ticketTypeId)).thenAnswer(invocation -> {
            int before = available.getAndUpdate(v -> v > 0 ? v - 1 : v);
            return before > 0 ? 1 : 0;
        });

        when(ticketRepository.saveAndFlush(any(Ticket.class))).thenAnswer(invocation -> {
            Ticket ticket = invocation.getArgument(0);
            ticket.setId(UUID.randomUUID());
            return ticket;
        });
        when(qrCodeRepository.saveAndFlush(any(QrCode.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TicketServiceImpl service = new TicketServiceImpl(
                ticketRepository, ticketTypeRepository, qrCodeService, eventClient);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> first = pool.submit(() -> attemptPurchase(service, ticketTypeId, start));
            Future<Boolean> second = pool.submit(() -> attemptPurchase(service, ticketTypeId, start));
            start.countDown();

            int successes = (first.get(5, TimeUnit.SECONDS) ? 1 : 0)
                    + (second.get(5, TimeUnit.SECONDS) ? 1 : 0);

            assertEquals(1, successes, "exactly one buyer should get the last ticket");
            assertEquals(0, available.get());
            verify(ticketRepository, times(1)).saveAndFlush(any(Ticket.class));
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean attemptPurchase(TicketServiceImpl service, UUID ticketTypeId, CountDownLatch start)
            throws InterruptedException {
        start.await();
        try {
            service.purchaseTicket(UUID.randomUUID(), ticketTypeId);
            return true;
        } catch (BadRequestException soldOut) {
            return false;
        }
    }
}
