package com.supportplatform.integration.modules.studio.entity;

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
@Table(name = "integrations")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IntegrationEntity {

    @Id
    private UUID id;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "integration_type", nullable = false, length = 40)
    private String integrationType;

    @Column(name = "auth_strategy", nullable = false, length = 64)
    private String authStrategy;

    @Column(name = "transport_mode", nullable = false, length = 64)
    private String transportMode;

    @Column(name = "sdk_key_id", nullable = false, unique = true, length = 100)
    private String sdkKeyId;

    @Column(name = "health_status", nullable = false, length = 40)
    private String healthStatus;

    @Column(name = "base_url", length = 500)
    private String baseUrl;

    @Column(name = "auth_header_name", length = 80)
    private String authHeaderName;

    @Column(name = "secret_reference", length = 255)
    private String secretReference;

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
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
