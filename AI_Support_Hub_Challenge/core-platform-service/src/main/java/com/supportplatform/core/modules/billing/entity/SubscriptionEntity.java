package com.supportplatform.core.modules.billing.entity;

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
@Table(name = "subscriptions", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionEntity extends CommonAuditEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "organization_id", nullable = false, unique = true)
    private UUID organizationId;

    @Column(name = "plan_code", nullable = false, length = 32)
    private String planCode;

    @Column(name = "billing_cycle", nullable = false, length = 16)
    private String billingCycle;

    @Column(name = "included_monthly_credits", nullable = false)
    private Long includedMonthlyCredits;

    @Column(name = "ai_monthly_limit_credits", nullable = false)
    private Long aiMonthlyLimitCredits;

    @Column(name = "max_agent_seats", nullable = false)
    private Integer maxAgentSeats;

    @Column(name = "monthly_conversation_limit", nullable = false)
    @Builder.Default
    private Long monthlyConversationLimit = 1000L;

    @Column(name = "monthly_voice_minutes_limit", nullable = false)
    @Builder.Default
    private Integer monthlyVoiceMinutesLimit = 500;

    @Column(name = "monthly_whatsapp_limit", nullable = false)
    @Builder.Default
    private Long monthlyWhatsappLimit = 5000L;

    @Column(name = "monthly_email_limit", nullable = false)
    @Builder.Default
    private Long monthlyEmailLimit = 5000L;

    @Column(name = "storage_limit_mb", nullable = false)
    @Builder.Default
    private Long storageLimitMb = 2048L;

    @Column(name = "entitlements", nullable = false, length = 500)
    private String entitlements;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "current_period_start", nullable = false)
    private Instant currentPeriodStart;

    @Column(name = "current_period_end", nullable = false)
    private Instant currentPeriodEnd;
}
