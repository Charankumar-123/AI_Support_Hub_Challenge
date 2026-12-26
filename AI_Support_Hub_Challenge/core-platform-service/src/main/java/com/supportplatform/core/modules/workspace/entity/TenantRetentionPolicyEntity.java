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
import java.util.UUID;

@Entity
@Table(name = "tenant_retention_policies")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantRetentionPolicyEntity {

    @Id
    private UUID id;

    @Column(name = "ticket_retention_days", nullable = false)
    private Integer ticketRetentionDays;

    @Column(name = "audit_log_retention_days", nullable = false)
    private Integer auditLogRetentionDays;

    @Column(name = "attachment_retention_days", nullable = false)
    private Integer attachmentRetentionDays;

    @Column(name = "pii_masking_enabled", nullable = false)
    private Boolean piiMaskingEnabled;

    @Column(name = "updated_by_user_id")
    private UUID updatedByUserId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    protected void onSave() {
        if (id == null) id = UUID.randomUUID();
        if (ticketRetentionDays == null) ticketRetentionDays = 365;
        if (auditLogRetentionDays == null) auditLogRetentionDays = 730;
        if (attachmentRetentionDays == null) attachmentRetentionDays = 180;
        if (piiMaskingEnabled == null) piiMaskingEnabled = true;
        updatedAt = Instant.now();
    }
}
