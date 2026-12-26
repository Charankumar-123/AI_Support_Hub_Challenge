package com.supportplatform.core.modules.platformops.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.OrganizationDetailDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.OrganizationSummaryDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.OrganizationUsageSummaryDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.RegisterOrganizationRequestDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.UpdateOrganizationSubscriptionRequestDto;
import com.supportplatform.core.modules.platformops.dto.request.UpdateTenantStatusRequestDto;
import com.supportplatform.core.modules.platformops.service.PlatformOrganizationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
 * Standardized Phase 1 Platform Organization Lifecycle Controller:
 * POST/GET /api/v1/platform/organizations, GET /{id}, PATCH /{id}/status, PATCH /{id}/subscription.
 */
@RestController
@RequestMapping("/api/v1/platform/organizations")
@RequiredArgsConstructor
public class PlatformOrganizationController {

    private final PlatformOrganizationService organizationService;

    @PostMapping
    @PreAuthorize("hasAuthority('FUNC_TENANT_STATUS_MANAGE') or hasAuthority('ROLE_PLATFORM_SUPER_ADMIN')")
    public ResponseEntity<APIResponse<OrganizationDetailDto>> registerOrganization(
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor,
            @Valid @RequestBody RegisterOrganizationRequestDto request) {
        OrganizationDetailDto created = organizationService.registerOrganization(actor, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>(
                        "Organization registered, 3-database schemas provisioned, and Tenant Admin invitation issued.",
                        HttpStatus.CREATED,
                        created)));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('FUNC_TENANT_REGISTRY_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<OrganizationSummaryDto>>> listOrganizations(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Organizations loaded.",
                HttpStatus.OK,
                organizationService.listOrganizations(status, search, page, size))));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('FUNC_TENANT_REGISTRY_VIEW')")
    public ResponseEntity<APIResponse<OrganizationDetailDto>> getOrganizationDetail(@PathVariable UUID id) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Organization detail loaded.",
                HttpStatus.OK,
                organizationService.getOrganizationDetail(id))));
    }

    @GetMapping("/{id}/usage")
    @PreAuthorize("hasAuthority('FUNC_TENANT_REGISTRY_VIEW') or hasAuthority('FUNC_PLAN_CATALOG_VIEW')")
    public ResponseEntity<APIResponse<OrganizationUsageSummaryDto>> getOrganizationUsage(@PathVariable UUID id) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Organization subscription usage summary loaded.",
                HttpStatus.OK,
                organizationService.getOrganizationUsage(id))));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('FUNC_TENANT_STATUS_MANAGE')")
    public ResponseEntity<APIResponse<OrganizationDetailDto>> updateOrganizationStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTenantStatusRequestDto body) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Organization status updated to " + body.getStatus().toUpperCase() + ".",
                HttpStatus.OK,
                organizationService.updateOrganizationStatus(id, body))));
    }

    @PatchMapping("/{id}/subscription")
    @PreAuthorize("hasAuthority('FUNC_TENANT_STATUS_MANAGE') or hasAuthority('FUNC_PLAN_CATALOG_MANAGE')")
    public ResponseEntity<APIResponse<OrganizationDetailDto>> updateOrganizationSubscription(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateOrganizationSubscriptionRequestDto body) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Organization subscription, agent seats, and AI usage limit updated.",
                HttpStatus.OK,
                organizationService.updateOrganizationSubscription(id, body))));
    }

    @PostMapping("/{id}/invitations/resend")
    @PreAuthorize("hasAuthority('FUNC_TENANT_STATUS_MANAGE')")
    public ResponseEntity<APIResponse<OrganizationDetailDto>> resendAdminInvitation(
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor,
            @PathVariable UUID id) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Fresh Tenant Admin invitation token generated.",
                HttpStatus.OK,
                organizationService.resendAdminInvitation(id, actor))));
    }
}
