package com.supportplatform.core.modules.platformops.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.modules.platformops.dto.request.UpdateTenantStatusRequestDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.OnboardingRegistrationSummaryDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.PlatformOverviewDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.SagaSummaryDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.TenantSummaryDto;
import com.supportplatform.core.modules.platformops.service.PlatformOpsService;
import com.supportplatform.core.modules.platformops.service.ServiceHealthSseBroadcaster;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/platform/ops")
@RequiredArgsConstructor
public class PlatformOpsController {

    private final PlatformOpsService platformOpsService;
    private final ServiceHealthSseBroadcaster serviceHealthSseBroadcaster;

    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('FUNC_SYSTEM_HEALTH_VIEW') or hasAuthority('FUNC_TENANT_REGISTRY_VIEW')")
    public ResponseEntity<APIResponse<PlatformOverviewDto>> getPlatformOverview() {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Platform overview loaded.", HttpStatus.OK,
                platformOpsService.getPlatformOverview())));
    }

    @GetMapping(value = "/health/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAuthority('FUNC_SYSTEM_HEALTH_VIEW') or hasAuthority('FUNC_TENANT_REGISTRY_VIEW')")
    public SseEmitter streamServiceHealth() {
        return serviceHealthSseBroadcaster.subscribe();
    }

    @GetMapping("/tenants")
    @PreAuthorize("hasAuthority('FUNC_TENANT_REGISTRY_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<TenantSummaryDto>>> listTenants(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tenants loaded.", HttpStatus.OK,
                platformOpsService.listTenants(page, size))));
    }

    @PatchMapping("/tenants/{organizationId}/status")
    @PreAuthorize("hasAuthority('FUNC_TENANT_STATUS_MANAGE')")
    public ResponseEntity<APIResponse<TenantSummaryDto>> updateTenantStatus(
            @PathVariable UUID organizationId,
            @Valid @RequestBody UpdateTenantStatusRequestDto body) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tenant status updated.", HttpStatus.OK,
                platformOpsService.updateTenantStatus(organizationId, body.getStatus()))));
    }

    @GetMapping("/sagas")
    @PreAuthorize("hasAuthority('FUNC_PROVISIONING_SAGA_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<SagaSummaryDto>>> listSagas(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Provisioning sagas loaded.", HttpStatus.OK,
                platformOpsService.listSagas(page, size))));
    }

    @PostMapping("/sagas/{registrationId}/retry")
    @PreAuthorize("hasAuthority('FUNC_PROVISIONING_SAGA_RETRY')")
    public ResponseEntity<APIResponse<SagaSummaryDto>> retrySaga(@PathVariable UUID registrationId) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Provisioning saga retried.", HttpStatus.OK,
                platformOpsService.retrySaga(registrationId))));
    }

    @GetMapping("/onboarding-registrations")
    @PreAuthorize("hasAuthority('FUNC_ONBOARDING_REGISTRATION_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<OnboardingRegistrationSummaryDto>>> listOnboardingRegistrations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Onboarding registrations loaded.", HttpStatus.OK,
                platformOpsService.listOnboardingRegistrations(page, size))));
    }
}
