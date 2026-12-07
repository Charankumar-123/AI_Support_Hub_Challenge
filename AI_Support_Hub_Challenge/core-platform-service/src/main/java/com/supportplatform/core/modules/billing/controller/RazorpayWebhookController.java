package com.supportplatform.core.modules.billing.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingProvisioningStatusResponseDto;
import com.supportplatform.core.modules.tenant.service.OnboardingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Authoritative Server-to-Server Razorpay Webhook Receiver.
 * Verifies X-Razorpay-Signature (HMAC-SHA256) and deduplicates X-Razorpay-Event-Id
 * before crediting wallet or starting the TenantProvisioningSagaOrchestrator.
 */
@RestController
@RequestMapping("/api/v1/public/webhooks/razorpay")
@RequiredArgsConstructor
public class RazorpayWebhookController {

    private final OnboardingService onboardingService;

    @PostMapping
    public ResponseEntity<APIResponse<OnboardingProvisioningStatusResponseDto>> receiveRazorpayWebhook(
            @RequestBody String rawPayload,
            @RequestHeader("X-Razorpay-Signature") String signatureHeader,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventIdHeader) {
        var response = onboardingService.processRazorpayWebhook(rawPayload, signatureHeader, eventIdHeader);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    @PostMapping("/simulate-capture/{registrationId}")
    public ResponseEntity<APIResponse<OnboardingProvisioningStatusResponseDto>> simulateWebhookCaptureInDevMode(
            @PathVariable("registrationId") UUID registrationId) {
        var response = onboardingService.simulateWebhookInDevMode(registrationId);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }
}
