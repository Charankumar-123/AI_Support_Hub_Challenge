package com.supportplatform.core.modules.workspace.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "conversations")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationEntity {

    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "channel_type", nullable = false, length = 32)
    private String channelType;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "ai_handled", nullable = false)
    private Boolean aiHandled;

    @Column(name = "assigned_agent_id")
    private UUID assignedAgentId;

    @Column(name = "ownership_state", nullable = false, length = 32)
    private String ownershipState;

    @Column(name = "queued_for_human_at")
    private Instant queuedForHumanAt;

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Column(name = "title", length = 255)
    private String title;

    @Column(name = "last_message_preview", length = 500)
    private String lastMessagePreview;

    @Column(name = "detected_intent", length = 80)
    private String detectedIntent;

    @Column(name = "sentiment", nullable = false, length = 24)
    private String sentiment;

    @Column(name = "resolution_type", nullable = false, length = 32)
    private String resolutionType;

    @Column(name = "duration_seconds", nullable = false)
    private Integer durationSeconds;

    @Column(name = "credits_billed", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditsBilled;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (aiHandled == null) aiHandled = true;
        if (ownershipState == null || ownershipState.isBlank()) ownershipState = "AI_ACTIVE";
        if (sentiment == null) sentiment = "NEUTRAL";
        if (resolutionType == null) resolutionType = "OPEN";
        if (durationSeconds == null) durationSeconds = 0;
        if (creditsBilled == null) creditsBilled = BigDecimal.ZERO.setScale(2);
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
