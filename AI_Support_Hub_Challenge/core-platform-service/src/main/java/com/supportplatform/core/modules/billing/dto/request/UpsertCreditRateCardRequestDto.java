package com.supportplatform.core.modules.billing.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpsertCreditRateCardRequestDto {

    @NotBlank(message = "Display name is required")
    private String displayName;

    @NotNull
    @DecimalMin(value = "0.00")
    private BigDecimal creditsPerUnit;

    @NotBlank(message = "Unit label is required")
    private String unitLabel;

    @NotBlank(message = "Charge policy is required")
    private String chargePolicy;

    private Boolean isActive;
}
