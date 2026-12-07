package com.supportplatform.core.modules.tenant.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Single-shot pre-checkout onboarding request:
 * Atomically validates org + admin details, locks server-side pricing,
 * creates Razorpay Order, and issues an HttpOnly onboarding claim cookie.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateCheckoutSessionRequestDto {

    @NotBlank(message = "Organization name is required")
    @Size(min = 2, max = 140)
    private String organizationName;

    @NotBlank(message = "Tenant key is required")
    @Size(min = 3, max = 32)
    @Pattern(regexp = "^[a-z][a-z0-9_]{2,31}$", message = "Tenant key must start with a lowercase letter and use only lowercase letters, numbers, and underscores.")
    private String tenantKey;

    @NotBlank(message = "Industry type is required")
    private String industryType;

    private String defaultTimezone;
    private String defaultLanguage;

    @NotBlank(message = "Admin full name is required")
    @Size(min = 2, max = 120)
    private String adminFullName;

    @NotBlank(message = "Admin email is required")
    @Email(message = "Valid work email is required")
    private String adminEmail;

    @NotBlank(message = "Admin phone is required")
    private String adminPhone;

    @NotBlank(message = "Admin password is required")
    @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
    private String adminPassword;

    @NotBlank(message = "Plan code is required")
    private String planCode;

    @NotBlank(message = "Billing cycle is required (MONTHLY or ANNUAL)")
    private String billingCycle;

    @NotBlank(message = "Credit pack code is required")
    private String creditPackCode;

    private Boolean autoRechargeEnabled;
    private Long autoRechargeThreshold;
    private Long autoRechargeAmount;
}
