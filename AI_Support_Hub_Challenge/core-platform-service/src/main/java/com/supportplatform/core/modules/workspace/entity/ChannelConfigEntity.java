package com.supportplatform.core.modules.workspace.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "channel_configs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChannelConfigEntity {

    @Id
    @Column(name = "channel_type", length = 32)
    private String channelType;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "is_enabled", nullable = false)
    private Boolean isEnabled;

    @Column(name = "provider_name", nullable = false, length = 64)
    private String providerName;

    @Column(name = "endpoint_address", length = 180)
    private String endpointAddress;

    @Column(name = "webhook_secret_ref", length = 180)
    private String webhookSecretRef;

    @Column(name = "welcome_message", nullable = false, length = 400)
    private String welcomeMessage;

    @Column(name = "config_json", columnDefinition = "TEXT")
    private String configJson;

    @Column(name = "encrypted_credentials", columnDefinition = "TEXT")
    private String encryptedCredentials;

    @Column(name = "credentials_hint", length = 64)
    private String credentialsHint;

    @Column(name = "allowed_domains", length = 500)
    private String allowedDomains;

    @Column(name = "last_tested_at")
    private Instant lastTestedAt;

    @Column(name = "last_test_status", length = 32)
    private String lastTestStatus;

    @Column(name = "last_test_message", length = 300)
    private String lastTestMessage;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    protected void onSave() {
        updatedAt = Instant.now();
    }
}
