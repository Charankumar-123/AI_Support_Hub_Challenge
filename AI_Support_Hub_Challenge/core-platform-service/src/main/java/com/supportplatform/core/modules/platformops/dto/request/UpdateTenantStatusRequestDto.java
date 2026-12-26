package com.supportplatform.core.modules.platformops.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateTenantStatusRequestDto {
    @NotBlank(message = "status is required")
    @Pattern(
            regexp = "(?i)^(ACTIVE|SUSPENDED|DEACTIVATED)$",
            message = "Tenant status must be ACTIVE, SUSPENDED, or DEACTIVATED"
    )
    private String status;

    @Size(max = 300, message = "Reason cannot exceed 300 characters")
    private String reason;
}
