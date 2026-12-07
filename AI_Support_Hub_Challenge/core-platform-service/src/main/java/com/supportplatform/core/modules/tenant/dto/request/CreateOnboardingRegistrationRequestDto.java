package com.supportplatform.core.modules.tenant.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateOnboardingRegistrationRequestDto {

    @NotBlank(message = "Organization name is required")
    @Size(min = 2, max = 150, message = "Organization name must be between 2 and 150 characters")
    private String organizationName;

    @NotBlank(message = "Organization tenant key is required")
    @Size(min = 3, max = 30, message = "Tenant key must be between 3 and 30 characters")
    private String tenantKey;

    @NotBlank(message = "Industry type is required")
    private String industryType;

    private String defaultTimezone;
    private String defaultLanguage;

    @NotBlank(message = "Admin full name is required")
    @Size(min = 2, max = 120, message = "Admin full name must be between 2 and 120 characters")
    private String adminFullName;

    @NotBlank(message = "Admin work email is required")
    @Email(message = "Valid admin email address is required")
    private String adminEmail;

    @NotBlank(message = "Admin phone number is required")
    private String adminPhone;

    @NotBlank(message = "Admin password is required")
    @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
    private String adminPassword;

    private String planCode;
    private String billingCycle;
    private String creditPackCode;
}
