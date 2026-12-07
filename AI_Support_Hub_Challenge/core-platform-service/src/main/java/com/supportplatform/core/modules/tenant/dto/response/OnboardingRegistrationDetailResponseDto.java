package com.supportplatform.core.modules.tenant.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OnboardingRegistrationDetailResponseDto {
    private UUID registrationId;
    private String organizationName;
    private String tenantKey;
    private String tenantSchema;
    private String industryType;
    private String adminFullName;
    private String adminEmail;
    private String planCode;
    private String billingCycle;
    private String creditPackCode;
    private long expectedAmountPaise;
    private long expectedPlanCredits;
    private long expectedTopUpCredits;
    private long expectedTotalCredits;
    private String status;
    private String claimToken;
    private String expiresAtUtc;
}
