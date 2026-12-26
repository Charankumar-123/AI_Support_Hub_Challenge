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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ticket_assignment")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketAssignmentEntity {

    @Id
    private UUID id;

    @Column(name = "ticket_id", nullable = false)
    private UUID ticketId;

    @Column(name = "assigned_agent_id")
    private UUID assignedAgentId;

    @Column(name = "assigned_team_id")
    private UUID assignedTeamId;

    @Column(name = "assigned_by_user_id")
    private UUID assignedByUserId;

    @Column(name = "assignment_method", nullable = false, length = 32)
    private String assignmentMethod;

    @Column(name = "routing_score", precision = 8, scale = 2)
    private BigDecimal routingScore;

    @Column(name = "routing_reason", length = 500)
    private String routingReason;

    @Column(name = "queue_wait_seconds", nullable = false)
    private Long queueWaitSeconds;

    @Column(name = "active", nullable = false)
    private Boolean active;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    @Column(name = "unassigned_at")
    private Instant unassignedAt;

    @PrePersist
    protected void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (queueWaitSeconds == null) queueWaitSeconds = 0L;
        if (active == null) active = true;
        if (assignedAt == null) assignedAt = Instant.now();
    }
}
