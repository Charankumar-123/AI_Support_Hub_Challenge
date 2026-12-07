package com.supportplatform.core.modules.workspace.dto.response;

import com.supportplatform.core.modules.billing.dto.response.CreditLedgerEntrySummaryResponseDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkspaceOverviewResponseDto {
    private UUID organizationId;
    private String organizationName;
    private String tenantKey;
    private String tenantSchema;
    private String industryType;
    private String organizationStatus;
    private String defaultTimezone;

    // Subscription Summary
    private String planCode;
    private String billingCycle;
    private long includedMonthlyCredits;
    private int maxAgentSeats;
    private List<String> entitlements;
    private String currentPeriodEndUtc;

    // Credit Wallet Summary (1 Credit = 1 Voice Minute, exact pro-rata)
    private BigDecimal availableCredits;
    private BigDecimal reservedCredits;
    private BigDecimal lifetimeGrantedCredits;
    private BigDecimal lifetimeConsumedCredits;
    private boolean autoRechargeEnabled;
    private BigDecimal autoRechargeThreshold;
    private BigDecimal autoRechargeAmount;
    private List<CreditLedgerEntrySummaryResponseDto> recentLedgerEntries;

    // 3-Database Infrastructure Status
    private boolean coreDatabaseSchemaProvisioned;
    private boolean aiKnowledgeSchemaProvisioned;
    private boolean integrationTunnelSchemaProvisioned;
    private int provisionedRolesCount;
    private int provisionedDepartmentsCount;
    private int provisionedSlaPoliciesCount;
    private List<String> sampleDepartmentNames;
    private String embeddedSdkQuickstartSnippet;
}
