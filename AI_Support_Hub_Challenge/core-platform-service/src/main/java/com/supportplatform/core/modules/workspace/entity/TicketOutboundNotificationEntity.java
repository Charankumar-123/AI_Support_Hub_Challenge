package com.supportplatform.core.modules.workspace.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ticket_outbound_notifications")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketOutboundNotificationEntity {

    @Id
    private UUID id;

    @Column(name = "ticket_id", nullable = false)
    private UUID ticketId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "channel_type", nullable = false, length = 32)
    private String channelType;

    @Column(name = "recipient_handle", nullable = false, length = 180)
    private String recipientHandle;

    @Column(name = "subject", length = 255)
    private String subject;

    @Column(name = "message_preview", nullable = false, columnDefinition = "TEXT")
    private String messagePreview;

    @Column(name = "tracking_url", nullable = false, length = 500)
    private String trackingUrl;

    @Column(name = "delivery_status", nullable = false, length = 32)
    private String deliveryStatus;

    @Column(name = "provider_reference", length = 160)
    private String providerReference;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (deliveryStatus == null) deliveryStatus = "DISPATCHED";
        if (createdAt == null) createdAt = Instant.now();
    }
}
