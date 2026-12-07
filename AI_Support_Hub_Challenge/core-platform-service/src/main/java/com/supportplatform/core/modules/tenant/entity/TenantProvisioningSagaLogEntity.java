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
@Table(name = "tenant_provisioning_saga_logs", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantProvisioningSagaLogEntity extends CommonAuditEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "registration_id", nullable = false, unique = true)
    private UUID registrationId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "tenant_schema", nullable = false, length = 48)
    private String tenantSchema;

    @Column(name = "current_step", nullable = false, length = 64)
    private String currentStep;

    @Column(name = "saga_status", nullable = false, length = 40)
    private String sagaStatus;

    @Column(name = "payment_and_wallet_committed", nullable = false)
    private Boolean paymentAndWalletCommitted;

    @Column(name = "core_schema_ready", nullable = false)
    private Boolean coreSchemaReady;

    @Column(name = "ai_schema_ready", nullable = false)
    private Boolean aiSchemaReady;

    @Column(name = "integration_schema_ready", nullable = false)
    private Boolean integrationSchemaReady;

    @Column(name = "retry_count", nullable = false)
    private Integer retryCount;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;
}
