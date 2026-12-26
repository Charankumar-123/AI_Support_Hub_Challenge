package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.InviteAgentRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.SeatQuotaSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.TenantAgentDetailDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.TenantAgentSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.UpdateAgentLifecycleStatusRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.UpdateTenantAgentRequestDto;
import com.supportplatform.core.modules.workspace.service.TenantAgentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Phase 3 Tenant Admin Agent & Team Member Management Controller:
 * /api/v1/tenant/agents/invite, GET /agents, GET /{id}, PATCH /{id}, PATCH /{id}/status, DELETE /{id} (soft deactivate).
 */
@RestController
@RequestMapping("/api/v1/tenant/agents")
@RequiredArgsConstructor
public class TenantAgentController {

    private final TenantAgentService agentService;

    @GetMapping("/quota")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_VIEW') or hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<SeatQuotaSummaryDto>> getSeatQuota(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Agent seat quota loaded.", HttpStatus.OK, agentService.getSeatQuotaSummary(principal))));
    }

    @PostMapping("/invite")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantAgentDetailDto>> inviteAgent(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody InviteAgentRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>(
                        "Agent invitation created within organization seat quota.",
                        HttpStatus.CREATED,
                        agentService.inviteAgent(principal, request))));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_VIEW') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<PagedResponse<TenantAgentSummaryDto>>> listAgents(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID teamId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Tenant agents loaded.",
                HttpStatus.OK,
                agentService.listAgents(principal, role, status, teamId, search, page, size))));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_VIEW') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<TenantAgentDetailDto>> getAgentDetail(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Agent detail loaded.", HttpStatus.OK, agentService.getAgentDetail(principal, id))));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantAgentDetailDto>> updateAgent(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTenantAgentRequestDto request) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Agent profile updated.", HttpStatus.OK, agentService.updateAgent(principal, id, request))));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantAgentDetailDto>> updateAgentStatus(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateAgentLifecycleStatusRequestDto request) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Agent status updated.", HttpStatus.OK, agentService.updateAgentStatus(principal, id, request))));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantAgentDetailDto>> deactivateAgent(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Agent soft-deactivated (historical ticket ownership and audit logs preserved).",
                HttpStatus.OK,
                agentService.softDeactivateAgent(principal, id))));
    }

    @PostMapping("/{id}/resend-invite")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantAgentDetailDto>> resendInvite(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Fresh agent invitation issued.", HttpStatus.OK, agentService.resendAgentInvite(principal, id))));
    }
}
