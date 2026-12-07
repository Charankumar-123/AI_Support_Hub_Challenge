package com.supportplatform.core.modules.tenant.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Zero-Tampering Order Request:
 * Accepts ONLY catalog identifiers (planCode, billingCycle, creditPackCode).
 * Never accepts prices, currency, or credit counts from the client.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePaymentOrderRequestDto {

    @NotBlank(message = "Subscription plan code is required")
    private String planCode;

    @NotBlank(message = "Billing cycle (MONTHLY or ANNUAL) is required")
    private String billingCycle;

    @NotBlank(message = "Initial credit pack code is required")
    private String creditPackCode;

    private Boolean autoRechargeEnabled;
    private Long autoRechargeThreshold;
    private Long autoRechargeAmount;
}
