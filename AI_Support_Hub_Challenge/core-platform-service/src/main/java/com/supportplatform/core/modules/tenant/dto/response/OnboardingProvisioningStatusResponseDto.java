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
public class OnboardingProvisioningStatusResponseDto {
    private UUID registrationId;
    private UUID organizationId;
    private String organizationName;
    private String tenantKey;
    private String tenantSchema;
    private String registrationStatus;
    private String paymentStatus;
    private String razorpayOrderId;
    private String razorpayPaymentId;
    private String verifiedVia;
    private long expectedAmountPaise;
    private long grantedTotalCredits;
    private String sagaStatus;
    private String currentStep;
    private boolean paymentAndWalletCommitted;
    private boolean coreSchemaReady;
    private boolean aiSchemaReady;
    private boolean integrationSchemaReady;
    private int retryCount;
    private String lastError;
    private boolean readyForAutoLogin;
}
