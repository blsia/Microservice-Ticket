package com.example.eventticketplatform.ticket.domain;

import jakarta.persistence.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "ticket")
@EntityListeners(AuditingEntityListener.class)
public class Ticket {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TicketStatus ticketStatus;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_type_id")
    private TicketType ticketType;

    @Column(name = "purchaser_id")
    private UUID purchaserId;

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL)
    private List<TicketValidation> validations = new ArrayList<>();

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL)
    private List<QrCode> qrCodes = new ArrayList<>();

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Ticket() {}
    public UUID getId() { return id; } public void setId(UUID id) { this.id = id; }
    public TicketStatus getTicketStatus() { return ticketStatus; } public void setTicketStatus(TicketStatus ticketStatus) { this.ticketStatus = ticketStatus; }
    public TicketType getTicketType() { return ticketType; } public void setTicketType(TicketType ticketType) { this.ticketType = ticketType; }
    public UUID getPurchaserId() { return purchaserId; } public void setPurchaserId(UUID purchaserId) { this.purchaserId = purchaserId; }
    public List<TicketValidation> getValidations() { return validations; } public void setValidations(List<TicketValidation> validations) { this.validations = validations; }
    public List<QrCode> getQrCodes() { return qrCodes; } public void setQrCodes(List<QrCode> qrCodes) { this.qrCodes = qrCodes; }
    public LocalDateTime getCreatedAt() { return createdAt; } public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; } public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
