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
public class CreditLedgerEntrySummaryResponseDto {
    private UUID id;
    private String entryType;
    private BigDecimal creditDelta;
    private BigDecimal balanceAfter;
    private String usageCategory;
    private String description;
    private String idempotencyKey;
    private String createdAtUtc;
}
