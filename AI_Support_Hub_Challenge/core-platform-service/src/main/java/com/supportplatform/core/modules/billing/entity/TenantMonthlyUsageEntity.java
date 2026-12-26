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

import java.util.UUID;

@Entity
@Table(name = "tenant_monthly_usage", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantMonthlyUsageEntity extends CommonAuditEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "usage_month", nullable = false, length = 7)
    private String usageMonth;

    @Column(name = "conversations_count", nullable = false)
    @Builder.Default
    private Long conversationsCount = 0L;

    @Column(name = "ai_turns_count", nullable = false)
    @Builder.Default
    private Long aiTurnsCount = 0L;

    @Column(name = "ai_tokens_used", nullable = false)
    @Builder.Default
    private Long aiTokensUsed = 0L;

    @Column(name = "voice_seconds_used", nullable = false)
    @Builder.Default
    private Long voiceSecondsUsed = 0L;

    @Column(name = "whatsapp_messages_count", nullable = false)
    @Builder.Default
    private Long whatsappMessagesCount = 0L;

    @Column(name = "email_messages_count", nullable = false)
    @Builder.Default
    private Long emailMessagesCount = 0L;

    @Column(name = "storage_bytes_used", nullable = false)
    @Builder.Default
    private Long storageBytesUsed = 0L;
}
