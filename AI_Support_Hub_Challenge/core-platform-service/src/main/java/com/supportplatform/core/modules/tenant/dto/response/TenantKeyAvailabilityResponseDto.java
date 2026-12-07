package com.supportplatform.core.modules.tenant.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantKeyAvailabilityResponseDto {
    private String requestedKey;
    private String normalizedTenantKey;
    private String targetTenantSchema;
    private boolean available;
    private String message;
}
