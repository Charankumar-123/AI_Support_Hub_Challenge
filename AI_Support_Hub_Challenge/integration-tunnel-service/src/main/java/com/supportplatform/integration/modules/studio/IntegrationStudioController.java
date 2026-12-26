package com.supportplatform.integration.modules.studio;

import com.supportplatform.integration.global.security.TenantJwtPrincipal;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.CreateIntegrationRequestDto;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.CreateMappingRequestDto;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.RegisterConnectorRequestDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/integrations")
@RequiredArgsConstructor
public class IntegrationStudioController {

    private final IntegrationStudioService studioService;

    @GetMapping
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_VIEW')")
    public ResponseEntity<Map<String, Object>> listIntegrations(@AuthenticationPrincipal TenantJwtPrincipal principal) {
        return ResponseEntity.ok(IntegrationStudioDtos.ok("Integrations loaded.", 200, studioService.listIntegrations(principal)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_MANAGE')")
    public ResponseEntity<Map<String, Object>> createIntegration(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @Valid @RequestBody CreateIntegrationRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(IntegrationStudioDtos.ok("Integration created with SDK key.", 201,
                        studioService.createIntegration(principal, req)));
    }

    @PostMapping("/{integrationId}/rotate-key")
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_MANAGE')")
    public ResponseEntity<Map<String, Object>> rotateSdkKey(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID integrationId) {
        return ResponseEntity.ok(IntegrationStudioDtos.ok("SDK key rotated.", 200,
                studioService.rotateSdkKey(principal, integrationId)));
    }

    @PostMapping("/{integrationId}/test")
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_MANAGE')")
    public ResponseEntity<Map<String, Object>> testIntegration(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID integrationId) {
        return ResponseEntity.ok(IntegrationStudioDtos.ok("Integration health check completed.", 200,
                studioService.testIntegration(principal, integrationId)));
    }

    @GetMapping("/{integrationId}/mappings")
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_VIEW')")
    public ResponseEntity<Map<String, Object>> listMappings(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID integrationId) {
        return ResponseEntity.ok(IntegrationStudioDtos.ok("Tool mappings loaded.", 200,
                studioService.listMappings(principal, integrationId)));
    }

    @PostMapping("/{integrationId}/mappings")
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_MANAGE')")
    public ResponseEntity<Map<String, Object>> createMapping(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID integrationId,
            @Valid @RequestBody CreateMappingRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(IntegrationStudioDtos.ok("Tool mapping created.", 201,
                        studioService.createMapping(principal, integrationId, req)));
    }

    @GetMapping("/connectors")
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_VIEW')")
    public ResponseEntity<Map<String, Object>> listConnectors(@AuthenticationPrincipal TenantJwtPrincipal principal) {
        return ResponseEntity.ok(IntegrationStudioDtos.ok("Outbound connectors loaded.", 200,
                studioService.listConnectors(principal)));
    }

    @PostMapping("/connectors")
    @PreAuthorize("hasAuthority('FUNC_INTEGRATION_MANAGE')")
    public ResponseEntity<Map<String, Object>> registerConnector(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @Valid @RequestBody RegisterConnectorRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(IntegrationStudioDtos.ok("Outbound connector registered.", 201,
                        studioService.registerConnector(principal, req)));
    }
}
