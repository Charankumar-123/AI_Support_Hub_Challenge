package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.CreateTenantUserRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.TenantRbacCatalogDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.TenantUserDetailDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.TenantUserSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.UpdateTenantUserAccessRequestDto;
import com.supportplatform.core.modules.workspace.service.TenantRbacService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspace/iam")
@RequiredArgsConstructor
public class TenantIamController {

    private final TenantRbacService tenantRbacService;

    @GetMapping("/rbac-catalog")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_VIEW') or hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantRbacCatalogDto>> getRbacCatalog(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tenant RBAC catalog loaded.", HttpStatus.OK,
                tenantRbacService.getRbacCatalog(principal))));
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<TenantUserSummaryDto>>> listUsers(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Organization staff users loaded.", HttpStatus.OK,
                tenantRbacService.listTenantUsers(principal, page, size))));
    }

    @GetMapping("/users/{userId}")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_VIEW')")
    public ResponseEntity<APIResponse<TenantUserDetailDto>> getUserDetail(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID userId) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Staff user detail loaded.", HttpStatus.OK,
                tenantRbacService.getTenantUserDetail(principal, userId))));
    }

    @PostMapping("/users")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantUserDetailDto>> createUser(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody CreateTenantUserRequestDto request) {
        TenantUserDetailDto created = tenantRbacService.createTenantUser(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Staff user created with assigned role and functionalities.", HttpStatus.CREATED, created)));
    }

    @PutMapping("/users/{userId}/access")
    @PreAuthorize("hasAuthority('FUNC_TENANT_USER_MANAGE')")
    public ResponseEntity<APIResponse<TenantUserDetailDto>> updateUserAccess(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateTenantUserAccessRequestDto request) {
        TenantUserDetailDto updated = tenantRbacService.updateTenantUserAccess(principal, userId, request);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Staff user access and overrides updated.", HttpStatus.OK, updated)));
    }
}
