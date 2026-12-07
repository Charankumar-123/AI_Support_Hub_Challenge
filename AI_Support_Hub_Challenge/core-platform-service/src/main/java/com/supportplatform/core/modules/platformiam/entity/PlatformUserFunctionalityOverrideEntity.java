package com.supportplatform.core.modules.platformiam.entity;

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
@Table(name = "platform_user_functionality_overrides", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformUserFunctionalityOverrideEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "platform_user_id", nullable = false)
    private UUID platformUserId;

    @Column(name = "functionality_code", nullable = false, length = 64)
    private String functionalityCode;

    @Column(name = "override_type", nullable = false, length = 16)
    private String overrideType; // "GRANT" or "REVOKE"

    @Column(name = "granted_by_user_id")
    private UUID grantedByUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }
}
