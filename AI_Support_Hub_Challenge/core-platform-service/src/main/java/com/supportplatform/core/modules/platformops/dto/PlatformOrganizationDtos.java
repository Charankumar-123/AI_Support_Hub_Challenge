package com.supportplatform.core.modules.platformops.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public class PlatformOrganizationDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RegisterOrganizationRequestDto {
        @NotBlank(message = "Organization name is required")
        @Size(min = 2, max = 160, message = "Organization name must be between 2 and 160 characters")
        private String organizationName;

        @Size(max = 40, message = "Tenant key cannot exceed 40 characters")
        private String tenantKey;

        @NotBlank(message = "Admin full name is required")
        @Size(min = 2, max = 120, message = "Admin full name must be between 2 and 120 characters")
        private String adminFullName;

        @NotBlank(message = "Admin email is required")
        @Email(message = "Valid admin email is required")
        private String adminEmail;

        @Size(max = 32, message = "Phone number cannot exceed 32 characters")
        private String adminPhone;

        private String industryType;
        private String defaultTimezone;
        private String defaultLanguage;

        @NotBlank(message = "Plan code is required")
        private String planCode;

        @Pattern(regexp = "(?i)^(MONTHLY|ANNUAL)$", message = "Billing cycle must be MONTHLY or ANNUAL")
        private String billingCycle;

        @Min(value = 1, message = "Maximum agents must be at least 1")
        @Max(value = 5000, message = "Maximum agents cannot exceed 5000")
        private Integer maxAgentSeats;

        @Min(value = 0, message = "AI usage limit cannot be negative")
        @Max(value = 100000000, message = "AI usage limit exceeds maximum cap")
        private Long aiMonthlyLimitCredits;

        @Size(min = 8, max = 128, message = "Initial password must be between 8 and 128 characters if provided")
        private String initialPassword;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateOrganizationSubscriptionRequestDto {
        @NotBlank(message = "Plan code is required")
        private String planCode;

        @Pattern(regexp = "(?i)^(MONTHLY|ANNUAL)$", message = "Billing cycle must be MONTHLY or ANNUAL")
        private String billingCycle;

        @NotNull(message = "maxAgentSeats is required")
        @Min(value = 1, message = "Maximum agents must be at least 1")
        @Max(value = 5000, message = "Maximum agents cannot exceed 5000")
        private Integer maxAgentSeats;

        @NotNull(message = "aiMonthlyLimitCredits is required")
        @Min(value = 0, message = "AI usage limit cannot be negative")
        @Max(value = 100000000, message = "AI usage limit exceeds maximum cap")
        private Long aiMonthlyLimitCredits;

        @Min(value = 1)
        private Long monthlyConversationLimit;

        @Min(value = 0)
        private Integer monthlyVoiceMinutesLimit;

        @Min(value = 0)
        private Long monthlyWhatsappLimit;

        @Min(value = 0)
        private Long monthlyEmailLimit;

        @Min(value = 10)
        private Long storageLimitMb;

        private Boolean syncWalletToLimit;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrganizationSummaryDto {
        private UUID organizationId;
        private String organizationName;
        private String tenantKey;
        private String tenantSchema;
        private String adminEmail;
        private String industryType;
        private String status;
        private UUID subscriptionId;
        private String planCode;
        private String billingCycle;
        private Integer maxAgentSeats;
        private Long aiUsageLimitCredits;
        private BigDecimal availableCredits;
        private BigDecimal consumedCredits;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrganizationDetailDto {
        private UUID organizationId;
        private String organizationName;
        private String tenantKey;
        private String tenantSchema;
        private String adminEmail;
        private String industryType;
        private String isolationMode;
        private String status;
        private String suspendedReason;
        private String deactivatedAtUtc;
        private String defaultTimezone;
        private String defaultLanguage;
        private UUID subscriptionId;
        private String planCode;
        private String billingCycle;
        private String subscriptionStatus;
        private Integer maxAgentSeats;
        private Long aiUsageLimitCredits;
        private Long includedMonthlyCredits;
        private Long monthlyConversationLimit;
        private Integer monthlyVoiceMinutesLimit;
        private Long monthlyWhatsappLimit;
        private Long monthlyEmailLimit;
        private Long storageLimitMb;
        private List<String> entitlements;
        private String currentPeriodEndUtc;
        private BigDecimal availableCredits;
        private BigDecimal reservedCredits;
        private BigDecimal consumedCredits;
        private int activeStaffCount;
        private boolean coreSchemaReady;
        private boolean aiSchemaReady;
        private boolean integrationSchemaReady;
        private String latestInvitationStatus;
        private String latestInvitationEmail;
        private String invitationExpiresAtUtc;
        private String invitationToken;
        private String invitationUrl;
        private String createdAtUtc;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AcceptInviteRequestDto {
        @NotBlank(message = "Invitation token is required")
        private String token;

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 128, message = "Password must be between 8 and 128 characters")
        private String password;

        @Size(max = 120, message = "Full name cannot exceed 120 characters")
        private String fullName;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InvitationPreviewDto {
        private UUID organizationId;
        private String organizationName;
        private String tenantKey;
        private String email;
        private String fullName;
        private String roleCode;
        private String status;
        private boolean valid;
        private String expiresAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrganizationUsageSummaryDto {
        private UUID organizationId;
        private String organizationName;
        private String tenantKey;
        private String usageMonth;
        private String planCode;
        private String billingCycle;
        private int activeAgents;
        private int maxAgentSeats;
        private long conversationsUsed;
        private long monthlyConversationLimit;
        private long aiTurnsUsed;
        private long aiTokensUsed;
        private long aiMonthlyLimitCredits;
        private BigDecimal availableCredits;
        private BigDecimal consumedCredits;
        private long voiceSecondsUsed;
        private int monthlyVoiceMinutesLimit;
        private long whatsappMessagesUsed;
        private long monthlyWhatsappLimit;
        private long emailMessagesUsed;
        private long monthlyEmailLimit;
        private long storageBytesUsed;
        private long storageLimitMb;
        private String currentPeriodEndUtc;
    }
}
