package com.supportplatform.core.modules.widget.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "conversation_pending_actions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationPendingActionEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "external_customer_id", nullable = false, length = 64)
    private String externalCustomerId;

    @Column(name = "tool_name", nullable = false, length = 100)
    private String toolName;

    @Column(name = "action_type", nullable = false, length = 64)
    private String actionType;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "order_number", length = 64)
    private String orderNumber;

    @Column(name = "payload_json", columnDefinition = "TEXT")
    private String payloadJson;

    @Column(name = "confirmation_prompt", columnDefinition = "TEXT")
    private String confirmationPrompt;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "risk_level", nullable = false, length = 24)
    private String riskLevel;

    @Column(name = "status", nullable = false, length = 40)
    private String status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (expiresAt == null) expiresAt = now.plus(15, ChronoUnit.MINUTES);
        if (riskLevel == null || riskLevel.isBlank()) riskLevel = "MEDIUM";
        if (status == null || status.isBlank()) status = "PENDING_CUSTOMER_CONFIRMATION";
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
