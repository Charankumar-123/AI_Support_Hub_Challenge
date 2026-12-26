package com.supportplatform.core.modules.omnichannel.controller;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.FinalizeVoiceCallRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.RecordStreamedVoiceTurnRequestDto;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * Internal Server-to-Server Omnichannel Persistence Controller.
 * Strictly requires a cryptographically matching X-Internal-Gateway-Secret header and is
 * blocked from external internet ingress at api-gateway-service.
 */
@RestController
@RequestMapping("/api/v1/internal/channels/{tenantKey}")
@RequiredArgsConstructor
public class OmnichannelInternalController {

    private final OmnichannelOrchestrationService orchestrationService;

    @Value("${platform.security.gateway-shared-secret}")
    private String gatewaySharedSecret;

    @PostMapping("/web-voice/record-turn")
    public ResponseEntity<APIResponse<Map<String, Object>>> recordStreamedVoiceTurn(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String providedSecret,
            @Valid @RequestBody RecordStreamedVoiceTurnRequestDto req) {
        verifyInternalSecret(providedSecret);
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        try {
            TenantContextHolder.setTenantSchema(org.getTenantSchema());
            Map<String, Object> saved = orchestrationService.recordStreamedVoiceTurn(org, req);
            return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Streamed voice turn persisted.", HttpStatus.OK, saved)));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @PostMapping("/web-voice/finalize-call")
    public ResponseEntity<APIResponse<Map<String, Object>>> finalizeVoiceCall(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String providedSecret,
            @RequestBody FinalizeVoiceCallRequestDto req) {
        verifyInternalSecret(providedSecret);
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        try {
            TenantContextHolder.setTenantSchema(org.getTenantSchema());
            Map<String, Object> finalized = orchestrationService.finalizeVoiceCall(org, req);
            return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Voice call finalized and ticket ensured.", HttpStatus.OK, finalized)));
        } finally {
            TenantContextHolder.clear();
        }
    }

    private void verifyInternalSecret(String providedSecret) {
        if (providedSecret == null || gatewaySharedSecret == null || gatewaySharedSecret.isBlank()
                || !MessageDigest.isEqual(
                        gatewaySharedSecret.getBytes(StandardCharsets.UTF_8),
                        providedSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException("Forbidden: invalid internal service secret.", HttpStatus.FORBIDDEN);
        }
    }
}
