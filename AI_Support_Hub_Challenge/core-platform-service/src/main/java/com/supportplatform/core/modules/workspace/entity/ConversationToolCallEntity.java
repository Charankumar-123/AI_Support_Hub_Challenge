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
@Table(name = "conversation_tool_calls")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationToolCallEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "ticket_id")
    private UUID ticketId;

    @Column(name = "tool_name", nullable = false, length = 100)
    private String toolName;

    @Column(name = "risk_level", nullable = false, length = 24)
    private String riskLevel;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "sanitized_input", columnDefinition = "TEXT")
    private String sanitizedInput;

    @Column(name = "verified_output", columnDefinition = "TEXT")
    private String verifiedOutput;

    @Column(name = "latency_ms", nullable = false)
    private Integer latencyMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (riskLevel == null) riskLevel = "LOW";
        if (latencyMs == null) latencyMs = 0;
        if (createdAt == null) createdAt = Instant.now();
    }
}
