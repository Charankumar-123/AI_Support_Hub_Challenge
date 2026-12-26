package com.supportplatform.integration.modules.studio.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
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
@Table(name = "integration_mappings")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IntegrationMappingEntity {

    @Id
    private UUID id;

    @Column(name = "integration_id", nullable = false)
    private UUID integrationId;

    @Column(name = "tool_name", nullable = false, length = 100)
    private String toolName;

    @Column(name = "execution_mode", nullable = false, length = 40)
    private String executionMode;

    @Column(name = "auth_strategy", nullable = false, length = 64)
    private String authStrategy;

    @Column(name = "endpoint_or_action", nullable = false, length = 255)
    private String endpointOrAction;

    @Column(name = "http_method", nullable = false, length = 16)
    private String httpMethod;

    @Column(name = "request_transform_template", columnDefinition = "TEXT")
    private String requestTransformTemplate;

    @Column(name = "response_transform_template", columnDefinition = "TEXT")
    private String responseTransformTemplate;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
