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
@Table(name = "onboarding_registrations", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OnboardingRegistrationEntity extends CommonAuditEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "organization_name", nullable = false, length = 160)
    private String organizationName;

    @Column(name = "tenant_key", nullable = false, length = 40)
    private String tenantKey;

    @Column(name = "tenant_schema", nullable = false, length = 48)
    private String tenantSchema;

    @Column(name = "industry_type", nullable = false, length = 40)
    private String industryType;

    @Column(name = "default_timezone", nullable = false, length = 64)
    private String defaultTimezone;

    @Column(name = "default_language", nullable = false, length = 16)
    private String defaultLanguage;

    @Column(name = "admin_full_name", nullable = false, length = 120)
    private String adminFullName;

    @Column(name = "admin_email", nullable = false, length = 160)
    private String adminEmail;

    @Column(name = "admin_phone", nullable = false, length = 32)
    private String adminPhone;

    @Column(name = "admin_password_hash", nullable = false, length = 255)
    private String adminPasswordHash;

    @Column(name = "plan_code", nullable = false, length = 32)
    private String planCode;

    @Column(name = "billing_cycle", nullable = false, length = 16)
    private String billingCycle;

    @Column(name = "credit_pack_code", nullable = false, length = 32)
    private String creditPackCode;

    @Column(name = "auto_recharge_enabled", nullable = false)
    private Boolean autoRechargeEnabled;

    @Column(name = "auto_recharge_threshold", nullable = false)
    private Long autoRechargeThreshold;

    @Column(name = "auto_recharge_amount", nullable = false)
    private Long autoRechargeAmount;

    @Column(name = "expected_amount_paise", nullable = false)
    private Long expectedAmountPaise;

    @Column(name = "expected_plan_credits", nullable = false)
    private Long expectedPlanCredits;

    @Column(name = "expected_topup_credits", nullable = false)
    private Long expectedTopUpCredits;

    @Column(name = "expected_total_credits", nullable = false)
    private Long expectedTotalCredits;

    @Column(name = "status", nullable = false, length = 40)
    private String status;

    @Column(name = "claim_token_hash", nullable = false, length = 128)
    private String claimTokenHash;

    @Column(name = "session_claimed_at")
    private Instant sessionClaimedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "organization_id")
    private UUID organizationId;
}
