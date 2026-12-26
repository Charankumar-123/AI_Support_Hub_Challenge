package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.omnichannel.service.UnifiedCustomerIdentityService;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.UnifiedCustomerHistoryDto;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Staff 360-degree cross-channel customer identity & conversation correlation inspector.
 */
@RestController
@RequestMapping("/api/v1/workspace/customers")
@RequiredArgsConstructor
public class CustomerProfileWorkspaceController {

    private final UnifiedCustomerIdentityService identityService;
    private final TicketManagementService ticketManagementService;

    @GetMapping("/{customerId}/unified-history")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<UnifiedCustomerHistoryDto> getUnifiedCustomerHistory(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID customerId) {
        if (!ticketManagementService.canAgentAccessCustomer(principal, customerId)) {
            throw new ApiException(
                    "Access denied: customer tickets belong exclusively to another support agent.",
                    HttpStatus.FORBIDDEN);
        }
        UnifiedCustomerHistoryDto dto = identityService.buildUnifiedCustomerHistory(customerId);
        if (dto == null) {
            throw new ApiException("Customer not found.", HttpStatus.NOT_FOUND);
        }
        return APIResponse.ok("Unified customer history loaded.", 200, dto);
    }
}
