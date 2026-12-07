package com.supportplatform.core.modules.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MeterVoiceCallResponseDto {
    private UUID organizationId;
    private String callSessionId;
    private long connectedSeconds;
    private BigDecimal creditsCharged;
    private BigDecimal balanceAfter;
    private boolean idempotentReplay;
    private String usageCategory;
}
