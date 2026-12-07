package com.supportplatform.core.modules.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RazorpayOrderResponseDto {
    private UUID registrationId;
    private String razorpayOrderId;
    private String razorpayKeyId;
    private boolean simulationModeEnabled;
    private long expectedAmountPaise;
    private String currency;
    private String planCode;
    private String billingCycle;
    private String creditPackCode;
    private long expectedPlanCredits;
    private long expectedTopUpCredits;
    private long expectedTotalCredits;
    private String organizationName;
    private String adminEmail;
    private String adminPhone;
}
