package com.supportplatform.core.modules.billing.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpsertSubscriptionPlanRequestDto {

    @NotBlank(message = "Plan code is required")
    @Pattern(regexp = "^[A-Z0-9_]{2,32}$", message = "Plan code must be uppercase letters, numbers, or underscores.")
    private String planCode;

    @NotBlank(message = "Display name is required")
    private String displayName;

    @NotBlank(message = "Tagline is required")
    private String tagline;

    @NotNull
    @Min(0)
    private Long monthlyPricePaise;

    @NotNull
    @Min(0)
    private Long annualPricePaise;

    @NotNull
    @Min(0)
    private Integer monthlyPriceUsd;

    @NotNull
    @Min(0)
    private Long includedMonthlyCredits;

    @NotNull
    @Min(1)
    private Integer maxAgentSeats;

    private List<String> entitlements;
    private String highlightBadge;

    @NotNull
    @Min(1)
    private Integer sortOrder;

    private Boolean isActive;
}
