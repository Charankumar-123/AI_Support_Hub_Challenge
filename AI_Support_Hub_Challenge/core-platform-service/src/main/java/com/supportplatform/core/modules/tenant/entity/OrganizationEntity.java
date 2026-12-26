package com.supportplatform.core.modules.tenant.entity;

import com.supportplatform.core.global.entity.CommonAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "organizations", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationEntity extends CommonAuditEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tenant_key", nullable = false, unique = true, length = 40)
    private String tenantKey;

    @Column(name = "tenant_schema", nullable = false, unique = true, length = 48)
    private String tenantSchema;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "admin_email", length = 160)
    private String adminEmail;

    @Column(name = "industry_type", nullable = false, length = 40)
    private String industryType;

    @Column(name = "isolation_mode", nullable = false, length = 32)
    private String isolationMode;

    @Column(name = "status", nullable = false, length = 40)
    private String status;

    @Column(name = "suspended_reason", length = 300)
    private String suspendedReason;

    @Column(name = "deactivated_at")
    private Instant deactivatedAt;

    @Column(name = "default_timezone", nullable = false, length = 64)
    private String defaultTimezone;

    @Column(name = "default_language", nullable = false, length = 16)
    private String defaultLanguage;
}
