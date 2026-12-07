package com.supportplatform.core.modules.billing.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpsertCreditPackRequestDto {

    @NotBlank(message = "Pack code is required")
    @Pattern(regexp = "^[A-Z0-9_]{2,32}$", message = "Pack code must be uppercase letters, numbers, or underscores.")
    private String packCode;

    @NotBlank(message = "Display name is required")
    private String displayName;

    @NotNull
    @Min(0)
    private Long credits;

    @NotNull
    @Min(0)
    private Long pricePaise;

    @NotNull
    @Min(0)
    private Integer priceUsd;

    @NotNull
    @Min(0)
    private Integer bonusPercentage;

    @NotNull
    @Min(1)
    private Integer sortOrder;

    private Boolean isActive;
}
