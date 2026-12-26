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
@Table(name = "tickets")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketEntity {

    @Id
    private UUID id;

    @Column(name = "ticket_number", nullable = false, unique = true, length = 32)
    private String ticketNumber;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "conversation_id")
    private UUID conversationId;

    @Column(name = "department_id", nullable = false)
    private UUID departmentId;

    @Column(name = "support_team_id")
    private UUID supportTeamId;

    @Column(name = "assigned_agent_id")
    private UUID assignedAgentId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "category_code", nullable = false, length = 48)
    private String categoryCode;

    @Column(name = "source_channel", nullable = false, length = 32)
    private String sourceChannel;

    @Column(name = "parent_ticket_id")
    private UUID parentTicketId;

    @Column(name = "priority", nullable = false, length = 24)
    private String priority;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "subject", nullable = false, length = 255)
    private String subject;

    @Column(name = "resolution_summary", columnDefinition = "TEXT")
    private String resolutionSummary;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "queued_at")
    private Instant queuedAt;

    @Column(name = "first_assigned_at")
    private Instant firstAssignedAt;

    @Column(name = "assignment_method", length = 32)
    private String assignmentMethod;

    @Column(name = "first_responded_at")
    private Instant firstRespondedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "customer_unread_updates", nullable = false)
    private Integer customerUnreadUpdates;

    @Column(name = "agent_unread_customer_reply", nullable = false)
    private Boolean agentUnreadCustomerReply;

    @Column(name = "last_customer_reply_at")
    private Instant lastCustomerReplyAt;

    @Column(name = "last_agent_reply_at")
    private Instant lastAgentReplyAt;

    @Column(name = "sla_due_at")
    private Instant slaDueAt;

    @Column(name = "csat_rating")
    private Integer csatRating;

    @Column(name = "csat_feedback", columnDefinition = "TEXT")
    private String csatFeedback;

    @Column(name = "customer_confirmed_closed_at")
    private Instant customerConfirmedClosedAt;

    @Column(name = "external_thread_id", length = 180)
    private String externalThreadId;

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
        if (categoryCode == null || categoryCode.isBlank()) categoryCode = "GENERAL";
        if (sourceChannel == null || sourceChannel.isBlank()) sourceChannel = "WEB_TEXT_CHAT";
        if (customerUnreadUpdates == null) customerUnreadUpdates = 0;
        if (agentUnreadCustomerReply == null) agentUnreadCustomerReply = false;
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
