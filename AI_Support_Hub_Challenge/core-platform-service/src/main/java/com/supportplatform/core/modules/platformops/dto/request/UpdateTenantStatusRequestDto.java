package com.supportplatform.core.modules.platformops.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateTenantStatusRequestDto {
    @NotBlank(message = "status is required")
    @Pattern(regexp = "(?i)^(ACTIVE|SUSPENDED)$", message = "Tenant status must be ACTIVE or SUSPENDED")
    private String status;
}
