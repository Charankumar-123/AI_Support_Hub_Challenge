package com.supportplatform.ai.modules.platformllm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Single-row control-plane configuration storing the platform's active LLM provider & model.
 * Strictly stores ZERO API keys — all provider credentials remain exclusively in environment variables.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "platform_llm_settings", schema = "public")
public class PlatformLlmSettingsEntity {

    public static final String GLOBAL_ID = "GLOBAL_ACTIVE_LLM";

    @Id
    @Column(name = "id", length = 50)
    private String id;

    @Column(name = "active_provider", nullable = false, length = 40)
    private String activeProvider;

    @Column(name = "active_model", nullable = false, length = 120)
    private String activeModel;

    @Column(name = "updated_by", length = 150)
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
