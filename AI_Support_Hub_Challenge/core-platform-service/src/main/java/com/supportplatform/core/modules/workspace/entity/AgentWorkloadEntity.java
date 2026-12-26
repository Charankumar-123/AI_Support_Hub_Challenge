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
@Table(name = "agent_workload")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentWorkloadEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "active_ticket_count", nullable = false)
    private Integer activeTicketCount;

    @Column(name = "active_conversation_count", nullable = false)
    private Integer activeConversationCount;

    @Column(name = "last_assigned_at")
    private Instant lastAssignedAt;

    @Column(name = "round_robin_seq", nullable = false)
    private Long roundRobinSeq;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (id == null) id = UUID.randomUUID();
        if (activeTicketCount == null) activeTicketCount = 0;
        if (activeConversationCount == null) activeConversationCount = 0;
        if (roundRobinSeq == null) roundRobinSeq = 0L;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
