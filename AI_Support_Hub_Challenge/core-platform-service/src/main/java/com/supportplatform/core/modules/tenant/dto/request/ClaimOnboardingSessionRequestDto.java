package com.supportplatform.core.modules.tenant.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClaimOnboardingSessionRequestDto {

    @NotBlank(message = "One-time onboarding claim token is required")
    private String claimToken;
}
