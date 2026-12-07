package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.billing.dto.response.CreditLedgerEntrySummaryResponseDto;
import com.supportplatform.core.modules.workspace.dto.response.WorkspaceOverviewResponseDto;
import com.supportplatform.core.modules.workspace.service.TenantDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspace")
@RequiredArgsConstructor
public class TenantDashboardController {

    private final TenantDashboardService tenantDashboardService;

    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('FUNC_ORG_OVERVIEW_VIEW')")
    public ResponseEntity<APIResponse<WorkspaceOverviewResponseDto>> getWorkspaceOverview(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        WorkspaceOverviewResponseDto dto = tenantDashboardService.getWorkspaceOverview(principal);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Workspace overview loaded.", HttpStatus.OK, dto)));
    }

    @GetMapping("/credit-ledger")
    @PreAuthorize("hasAuthority('FUNC_BILLING_WALLET_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<CreditLedgerEntrySummaryResponseDto>>> getPagedCreditLedger(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PagedResponse<CreditLedgerEntrySummaryResponseDto> paged =
                tenantDashboardService.getPagedCreditLedger(principal, page, size);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Credit ledger fetched.", HttpStatus.OK, paged)));
    }
}
