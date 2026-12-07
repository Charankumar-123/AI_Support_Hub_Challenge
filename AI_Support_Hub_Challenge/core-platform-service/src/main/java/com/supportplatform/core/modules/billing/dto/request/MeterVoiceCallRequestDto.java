package com.supportplatform.core.modules.billing.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MeterVoiceCallRequestDto {

    private UUID organizationId;

    private String tenantKey;

    @NotBlank(message = "callSessionId is required")
    private String callSessionId;

    @NotNull(message = "connectedSeconds is required")
    @Min(value = 0, message = "connectedSeconds must be >= 0")
    private Long connectedSeconds;

    @NotBlank(message = "idempotencyKey is required")
    private String idempotencyKey;

    private String channel;
}
