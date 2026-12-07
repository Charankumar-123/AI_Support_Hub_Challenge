package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.billing.dto.response.CreditLedgerEntrySummaryResponseDto;
import com.supportplatform.core.modules.billing.entity.CreditLedgerEntryEntity;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.CreditLedgerEntryRepository;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantProvisioningSagaLogEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import com.supportplatform.core.modules.workspace.dto.response.WorkspaceOverviewResponseDto;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.SlaPolicyRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**
 * Single-Responsibility Workspace Overview & Credit Ledger Read Service.
 */
@Service
@RequiredArgsConstructor
public class TenantDashboardService {

    private final OrganizationRepository organizationRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final CreditWalletRepository walletRepository;
    private final CreditLedgerEntryRepository ledgerRepository;
    private final TenantProvisioningSagaLogRepository sagaLogRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final DepartmentRepository departmentRepository;
    private final SlaPolicyRepository slaPolicyRepository;

    @Transactional(readOnly = true)
    public WorkspaceOverviewResponseDto getWorkspaceOverview(AuthenticatedUserPrincipal principal) {
        OrganizationEntity org = organizationRepository.findById(principal.getOrganizationId()).orElseThrow();
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId()).orElseThrow();
        CreditWalletEntity wallet = walletRepository.findByOrganizationId(org.getId()).orElseThrow();
        var sagaOpt = sagaLogRepository.findByOrganizationId(org.getId());

        int rolesCount = (int) tenantRoleRepository.count();
        List<DepartmentEntity> departments = departmentRepository.findAllByOrderByIsDefaultDescNameAsc();
        int slasCount = (int) slaPolicyRepository.count();
        List<String> deptNames = departments.stream().map(DepartmentEntity::getName).toList();

        var recentLedgerPage = ledgerRepository.findByOrganizationIdOrderByCreatedAtDesc(
                org.getId(), PageRequest.of(0, 10));
        List<CreditLedgerEntrySummaryResponseDto> ledgerDtos = recentLedgerPage.getContent().stream()
                .map(this::toLedgerSummaryDto)
                .toList();

        String sdkSnippet = """
            @SupportController
            @RequiredArgsConstructor
            public class %sSupportActions {
                @SupportAction(name = "cancel_order", riskLevel = RiskLevel.MEDIUM, requiresConfirmation = true)
                public SupportActionResult<OrderSummaryDto> cancelOrder(
                        SupportExecutionContext ctx, // tenant="%s", verifiedCustomerId from session
                        @SupportParam(required = true) String orderId,
                        @SupportParam(required = true) String reason) {
                    return SupportActionResult.success(
                        orderService.cancelForCustomer(ctx.getVerifiedCustomerId(), orderId, reason)
                    );
                }
            }""".formatted(org.getIndustryType(), org.getTenantSchema());

        return WorkspaceOverviewResponseDto.builder()
                .organizationId(org.getId())
                .organizationName(org.getName())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .industryType(org.getIndustryType())
                .organizationStatus(org.getStatus())
                .defaultTimezone(org.getDefaultTimezone())
                .planCode(sub.getPlanCode())
                .billingCycle(sub.getBillingCycle())
                .includedMonthlyCredits(sub.getIncludedMonthlyCredits())
                .maxAgentSeats(sub.getMaxAgentSeats())
                .entitlements(Arrays.asList(sub.getEntitlements().split(",")))
                .currentPeriodEndUtc(sub.getCurrentPeriodEnd().toString())
                .availableCredits(wallet.getAvailableCredits())
                .reservedCredits(wallet.getReservedCredits())
                .lifetimeGrantedCredits(wallet.getLifetimeGrantedCredits())
                .lifetimeConsumedCredits(wallet.getLifetimeConsumedCredits())
                .autoRechargeEnabled(wallet.getAutoRechargeEnabled())
                .autoRechargeThreshold(wallet.getAutoRechargeThreshold())
                .autoRechargeAmount(wallet.getAutoRechargeAmount())
                .recentLedgerEntries(ledgerDtos)
                .coreDatabaseSchemaProvisioned(sagaOpt.map(TenantProvisioningSagaLogEntity::getCoreSchemaReady).orElse(true))
                .aiKnowledgeSchemaProvisioned(sagaOpt.map(TenantProvisioningSagaLogEntity::getAiSchemaReady).orElse(true))
                .integrationTunnelSchemaProvisioned(sagaOpt.map(TenantProvisioningSagaLogEntity::getIntegrationSchemaReady).orElse(true))
                .provisionedRolesCount(rolesCount)
                .provisionedDepartmentsCount(departments.size())
                .provisionedSlaPoliciesCount(slasCount)
                .sampleDepartmentNames(deptNames)
                .embeddedSdkQuickstartSnippet(sdkSnippet)
                .build();
    }

    @Transactional(readOnly = true)
    public PagedResponse<CreditLedgerEntrySummaryResponseDto> getPagedCreditLedger(
            AuthenticatedUserPrincipal principal, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        var pageEntities = ledgerRepository.findByOrganizationIdOrderByCreatedAtDesc(
                principal.getOrganizationId(), pageable);
        List<CreditLedgerEntrySummaryResponseDto> summaries = pageEntities.getContent().stream()
                .map(this::toLedgerSummaryDto)
                .toList();
        return PagedResponse.of(pageEntities, summaries);
    }

    private CreditLedgerEntrySummaryResponseDto toLedgerSummaryDto(CreditLedgerEntryEntity e) {
        return CreditLedgerEntrySummaryResponseDto.builder()
                .id(e.getId())
                .entryType(e.getEntryType())
                .creditDelta(e.getCreditDelta())
                .balanceAfter(e.getBalanceAfter())
                .usageCategory(e.getUsageCategory())
                .description(e.getDescription())
                .idempotencyKey(e.getIdempotencyKey())
                .createdAtUtc(e.getCreatedAt().toString())
                .build();
    }
}
