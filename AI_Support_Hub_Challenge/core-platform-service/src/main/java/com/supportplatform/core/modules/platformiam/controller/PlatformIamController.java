package com.supportplatform.core.modules.platformiam.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.platformiam.dto.request.CreatePlatformUserRequestDto;
import com.supportplatform.core.modules.platformiam.dto.request.UpdatePlatformUserAccessRequestDto;
import com.supportplatform.core.modules.platformiam.dto.response.PlatformRbacCatalogResponseDto;
import com.supportplatform.core.modules.platformiam.dto.response.PlatformUserDetailResponseDto;
import com.supportplatform.core.modules.platformiam.dto.response.PlatformUserSummaryResponseDto;
import com.supportplatform.core.modules.platformiam.service.PlatformRbacService;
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
@RequestMapping("/api/v1/platform/iam")
@RequiredArgsConstructor
public class PlatformIamController {

    private final PlatformRbacService platformRbacService;

    @GetMapping("/rbac-catalog")
    @PreAuthorize("hasAuthority('FUNC_PLATFORM_USER_VIEW') or hasAuthority('FUNC_PLATFORM_USER_MANAGE')")
    public ResponseEntity<APIResponse<PlatformRbacCatalogResponseDto>> getRbacCatalog() {
        PlatformRbacCatalogResponseDto catalog = platformRbacService.getRbacCatalog();
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Platform RBAC catalog retrieved.", HttpStatus.OK, catalog)));
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('FUNC_PLATFORM_USER_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<PlatformUserSummaryResponseDto>>> listPlatformUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PagedResponse<PlatformUserSummaryResponseDto> result = platformRbacService.listPlatformUsers(page, size);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Platform users retrieved.", HttpStatus.OK, result)));
    }

    @GetMapping("/users/{userId}")
    @PreAuthorize("hasAuthority('FUNC_PLATFORM_USER_VIEW')")
    public ResponseEntity<APIResponse<PlatformUserDetailResponseDto>> getPlatformUserDetail(
            @PathVariable UUID userId) {
        PlatformUserDetailResponseDto detail = platformRbacService.getPlatformUserDetail(userId);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Platform user detail retrieved.", HttpStatus.OK, detail)));
    }

    @PostMapping("/users")
    @PreAuthorize("hasAuthority('FUNC_PLATFORM_USER_MANAGE')")
    public ResponseEntity<APIResponse<PlatformUserDetailResponseDto>> createPlatformUser(
            @Valid @RequestBody CreatePlatformUserRequestDto request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        PlatformUserDetailResponseDto created = platformRbacService.createPlatformUser(request, principal.getUserId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Platform user created with assigned role and functionalities.", HttpStatus.CREATED, created)));
    }

    @PutMapping("/users/{userId}/access")
    @PreAuthorize("hasAuthority('FUNC_PLATFORM_USER_MANAGE')")
    public ResponseEntity<APIResponse<PlatformUserDetailResponseDto>> updatePlatformUserAccess(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdatePlatformUserAccessRequestDto request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        PlatformUserDetailResponseDto updated = platformRbacService.updatePlatformUserAccess(userId, request, principal.getUserId());
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Platform user role and functionality overrides updated.", HttpStatus.OK, updated)));
    }
}
