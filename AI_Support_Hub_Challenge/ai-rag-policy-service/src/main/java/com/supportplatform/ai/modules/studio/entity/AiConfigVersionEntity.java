package com.supportplatform.ai.modules.studio.entity;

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
@Table(name = "ai_config_versions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiConfigVersionEntity {

    @Id
    private UUID id;

    @Column(name = "ai_agent_id", nullable = false)
    private UUID aiAgentId;

    @Column(name = "version_number", nullable = false)
    private Integer versionNumber;

    @Column(name = "model_provider", nullable = false, length = 64)
    private String modelProvider;

    @Column(name = "model_name", nullable = false, length = 120)
    private String modelName;

    @Column(name = "confidence_threshold", nullable = false, precision = 4, scale = 2)
    private BigDecimal confidenceThreshold;

    @Column(name = "max_clarification_turns", nullable = false)
    private Integer maxClarificationTurns;

    @Column(name = "system_instructions", nullable = false, columnDefinition = "TEXT")
    private String systemInstructions;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
