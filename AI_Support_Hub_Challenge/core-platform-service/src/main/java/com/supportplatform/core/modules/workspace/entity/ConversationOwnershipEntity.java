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

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "conversation_ownership")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationOwnershipEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false, unique = true)
    private UUID conversationId;

    @Column(name = "ownership_state", nullable = false, length = 32)
    private String ownershipState;

    @Column(name = "active_agent_id")
    private UUID activeAgentId;

    @Column(name = "previous_agent_id")
    private UUID previousAgentId;

    @Column(name = "escalation_reason", length = 255)
    private String escalationReason;

    @Column(name = "ai_summary", columnDefinition = "TEXT")
    private String aiSummary;

    @Column(name = "queued_at")
    private Instant queuedAt;

    @Column(name = "taken_over_at")
    private Instant takenOverAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "queue_wait_seconds", nullable = false)
    private Long queueWaitSeconds;

    @Column(name = "state_sequence", nullable = false)
    private Long stateSequence;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (id == null) id = UUID.randomUUID();
        if (ownershipState == null) ownershipState = "AI_ACTIVE";
        if (queueWaitSeconds == null) queueWaitSeconds = 0L;
        if (stateSequence == null) stateSequence = 1L;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
