package com.supportplatform.core.modules.tenant.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.tenant.service.TenantPhoneRoutingService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Internal control-plane phone lookup used by voice-streaming-service to resolve
 * Twilio/Exotel dialed `To` numbers to the owning tenantKey.
 */
@RestController
@RequestMapping("/api/v1/public/internal/routing")
@RequiredArgsConstructor
public class TenantPhoneRoutingController {

    private final TenantPhoneRoutingService phoneRoutingService;

    @Value("${platform.security.gateway-shared-secret}")
    private String internalSharedSecret;

    @GetMapping("/resolve-phone")
    public ResponseEntity<APIResponse<Map<String, Object>>> resolveTenantByPhone(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String providedSecret,
            @RequestParam("phone") String phone) {
        if (providedSecret == null || !providedSecret.equals(internalSharedSecret)) {
            throw new ApiException("Unauthorized internal routing lookup.", HttpStatus.FORBIDDEN);
        }
        Map<String, Object> resolved = phoneRoutingService.resolveTenantByPhone(phone);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tenant resolved for phone number.", HttpStatus.OK, resolved)));
    }
}
