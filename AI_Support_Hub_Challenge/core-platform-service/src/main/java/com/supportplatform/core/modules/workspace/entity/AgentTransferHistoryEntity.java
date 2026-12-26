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
@Table(name = "agent_transfer_history")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentTransferHistoryEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id")
    private UUID conversationId;

    @Column(name = "ticket_id")
    private UUID ticketId;

    @Column(name = "from_owner_type", nullable = false, length = 24)
    private String fromOwnerType;

    @Column(name = "from_agent_id")
    private UUID fromAgentId;

    @Column(name = "to_owner_type", nullable = false, length = 24)
    private String toOwnerType;

    @Column(name = "to_agent_id")
    private UUID toAgentId;

    @Column(name = "transfer_type", nullable = false, length = 32)
    private String transferType;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }
}
