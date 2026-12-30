package com.example.eventticketplatform.ticket.domain;

import jakarta.persistence.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "ticket_validations")
@EntityListeners(AuditingEntityListener.class)
public class TicketValidation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TicketValidationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false)
    private TicketValidationMethod method;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id")
    private Ticket ticket;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public TicketValidation() {}
    public UUID getId() { return id; } public void setId(UUID id) { this.id = id; }
    public TicketValidationStatus getStatus() { return status; } public void setStatus(TicketValidationStatus status) { this.status = status; }
    public TicketValidationMethod getMethod() { return method; } public void setMethod(TicketValidationMethod method) { this.method = method; }
    public Ticket getTicket() { return ticket; } public void setTicket(Ticket ticket) { this.ticket = ticket; }
    public LocalDateTime getCreatedAt() { return createdAt; } public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; } public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
