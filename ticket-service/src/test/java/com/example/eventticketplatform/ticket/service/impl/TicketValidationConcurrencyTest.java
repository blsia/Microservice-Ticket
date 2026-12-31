package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.ticket.config.JpaConfig;
import com.example.eventticketplatform.ticket.domain.QrCode;
import com.example.eventticketplatform.ticket.domain.QrCodeStatus;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.domain.TicketStatus;
import com.example.eventticketplatform.ticket.domain.TicketValidation;
import com.example.eventticketplatform.ticket.domain.TicketValidationMethod;
import com.example.eventticketplatform.ticket.domain.TicketValidationStatus;
import com.example.eventticketplatform.ticket.repository.QrCodeRepository;
import com.example.eventticketplatform.ticket.repository.TicketRepository;
import com.example.eventticketplatform.ticket.repository.TicketValidationRepository;
import com.example.eventticketplatform.ticket.web.dto.TicketValidationResponseDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TicketValidationServiceImpl.class, JpaConfig.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicketValidationConcurrencyTest {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private TicketValidationServiceImpl service;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private QrCodeRepository qrCodeRepository;
    @Autowired
    private TicketValidationRepository ticketValidationRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void resetDatabaseAndWidenTheRaceWindow() throws Exception {
        ticketValidationRepository.deleteAll();
        qrCodeRepository.deleteAll();
        ticketRepository.deleteAll();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE OR REPLACE FUNCTION delay_validation_insert() RETURNS trigger AS $$
                    BEGIN
                        PERFORM pg_sleep(0.3);
                        RETURN NEW;
                    END;
                    $$ LANGUAGE plpgsql
                    """);
            statement.execute("DROP TRIGGER IF EXISTS delay_validation_insert ON ticket_validations");
            statement.execute("""
                    CREATE TRIGGER delay_validation_insert
                    BEFORE INSERT ON ticket_validations
                    FOR EACH ROW EXECUTE FUNCTION delay_validation_insert()
                    """);
        }
    }

    @Test
    void twoConcurrentScansOfSameQrCodeOnlyAllowOneValid() throws Exception {
        Ticket ticket = saveTicket();
        QrCode qrCode = saveQrCode(ticket);

        List<TicketValidationResponseDto> responses = scanConcurrently(
                List.of(qrCode.getId(), qrCode.getId()));

        assertExactlyOneValidAndOneInvalid(responses, ticket.getId());

        List<TicketValidation> persisted = ticketValidationRepository.findAll();
        assertEquals(2, persisted.size());
        assertEquals(1, persisted.stream()
                .filter(validation -> validation.getStatus() == TicketValidationStatus.VALID)
                .count());
    }

    @Test
    void twoConcurrentScansOfDifferentQrCodesForSameTicketOnlyAllowOneValid() throws Exception {
        Ticket ticket = saveTicket();
        QrCode firstQrCode = saveQrCode(ticket);
        QrCode secondQrCode = saveQrCode(ticket);

        List<TicketValidationResponseDto> responses = scanConcurrently(
                List.of(firstQrCode.getId(), secondQrCode.getId()));

        assertExactlyOneValidAndOneInvalid(responses, ticket.getId());

        long validRows = ticketValidationRepository.findAll().stream()
                .filter(validation -> validation.getStatus() == TicketValidationStatus.VALID)
                .count();
        assertEquals(1, validRows, "database must contain only one VALID validation");
    }

    @Test
    void uniqueViolationIsMappedToInvalid() {
        Ticket ticket = saveTicket();
        QrCode qrCode = saveQrCode(ticket);

        TicketValidation existing = new TicketValidation();
        existing.setStatus(TicketValidationStatus.VALID);
        existing.setMethod(TicketValidationMethod.QR_SCAN);
        existing.setTicket(ticket);
        ticketValidationRepository.saveAndFlush(existing);

        // Simulate a stale existence check racing past the partial unique index.
        TicketValidationRepository staleCheckRepository = (TicketValidationRepository) Proxy.newProxyInstance(
                TicketValidationRepository.class.getClassLoader(),
                new Class<?>[]{TicketValidationRepository.class},
                (proxy, method, args) -> {
                    if ("existsByTicketIdAndStatus".equals(method.getName())) {
                        return false;
                    }
                    try {
                        return method.invoke(ticketValidationRepository, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        TicketValidationServiceImpl racingService = new TicketValidationServiceImpl(
                qrCodeRepository, staleCheckRepository, transactionManager);

        TicketValidationResponseDto response =
                racingService.validate(qrCode.getId(), TicketValidationMethod.QR_SCAN);

        assertEquals(TicketValidationStatus.INVALID, response.getStatus());
        assertEquals(ticket.getId(), response.getTicketId());
        assertEquals(1, ticketValidationRepository.findAll().stream()
                .filter(validation -> validation.getStatus() == TicketValidationStatus.VALID)
                .count());
    }

    private Ticket saveTicket() {
        Ticket ticket = new Ticket();
        ticket.setTicketStatus(TicketStatus.PURCHASED);
        ticket.setPurchaserId(UUID.randomUUID());
        return ticketRepository.saveAndFlush(ticket);
    }

    private QrCode saveQrCode(Ticket ticket) {
        QrCode qrCode = new QrCode();
        qrCode.setId(UUID.randomUUID());
        qrCode.setStatus(QrCodeStatus.ACTIVE);
        qrCode.setValue("qr-value-" + qrCode.getId());
        qrCode.setTicket(ticket);
        return qrCodeRepository.saveAndFlush(qrCode);
    }

    private List<TicketValidationResponseDto> scanConcurrently(List<UUID> qrCodeIds) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<TicketValidationResponseDto> firstScan = scan(qrCodeIds.get(0), ready, start);
            Callable<TicketValidationResponseDto> secondScan = scan(qrCodeIds.get(1), ready, start);
            Future<TicketValidationResponseDto> first = pool.submit(firstScan);
            Future<TicketValidationResponseDto> second = pool.submit(secondScan);

            assertTrue(ready.await(5, TimeUnit.SECONDS), "scans did not start");
            start.countDown();

            return List.of(
                    first.get(15, TimeUnit.SECONDS),
                    second.get(15, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<TicketValidationResponseDto> scan(UUID qrCodeId, CountDownLatch ready,
                                                      CountDownLatch start) {
        return () -> {
            ready.countDown();
            assertTrue(start.await(5, TimeUnit.SECONDS), "start timed out");
            return service.validate(qrCodeId, TicketValidationMethod.QR_SCAN);
        };
    }

    private static void assertExactlyOneValidAndOneInvalid(List<TicketValidationResponseDto> responses,
                                                          UUID ticketId) {
        List<TicketValidationStatus> statuses = responses.stream()
                .map(TicketValidationResponseDto::getStatus)
                .toList();
        assertEquals(1, Collections.frequency(statuses, TicketValidationStatus.VALID),
                "exactly one concurrent scan should be VALID");
        assertEquals(1, Collections.frequency(statuses, TicketValidationStatus.INVALID),
                "the other concurrent scan should be INVALID");
        responses.forEach(response -> assertEquals(ticketId, response.getTicketId()));
    }
}
