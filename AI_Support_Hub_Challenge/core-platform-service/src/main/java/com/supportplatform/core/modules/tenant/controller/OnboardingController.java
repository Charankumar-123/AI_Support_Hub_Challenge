package com.supportplatform.core.modules.tenant.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.security.AuthCookieService;
import com.supportplatform.core.global.security.JwtTokenProvider;
import com.supportplatform.core.modules.billing.dto.response.PricingCatalogResponseDto;
import com.supportplatform.core.modules.billing.dto.response.RazorpayOrderResponseDto;
import com.supportplatform.core.modules.iam.dto.response.AuthSessionResponseDto;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.tenant.dto.request.ClaimOnboardingSessionRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreateCheckoutSessionRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreateOnboardingRegistrationRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreatePaymentOrderRequestDto;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingProvisioningStatusResponseDto;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingRegistrationDetailResponseDto;
import com.supportplatform.core.modules.tenant.dto.response.TenantKeyAvailabilityResponseDto;
import com.supportplatform.core.modules.tenant.service.OnboardingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/public/onboarding")
@RequiredArgsConstructor
public class OnboardingController {

    private final OnboardingService onboardingService;
    private final AuthCookieService authCookieService;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenService refreshTokenService;

    @GetMapping("/catalog")
    public ResponseEntity<APIResponse<PricingCatalogResponseDto>> getPricingCatalog() {
        var response = onboardingService.getPricingCatalog();
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    @GetMapping("/check-tenant-key")
    public ResponseEntity<APIResponse<TenantKeyAvailabilityResponseDto>> checkTenantKeyAvailability(
            @RequestParam("tenantKey") String tenantKey) {
        var response = onboardingService.checkTenantKeyAvailability(tenantKey);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    /**
     * Streamlined Single-Call Pre-Checkout:
     * Validates org + admin + plan, persists PENDING_PAYMENT registration, creates Razorpay order,
     * and sets HttpOnly edesk_onboarding_claim cookie.
     */
    @PostMapping("/checkout-session")
    public ResponseEntity<APIResponse<RazorpayOrderResponseDto>> createCheckoutSession(
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateCheckoutSessionRequestDto request,
            HttpServletResponse httpResponse) {
        OnboardingService.CheckoutSessionResult result = onboardingService.createCheckoutSession(request, idempotencyKey);
        if (result.rawClaimToken() != null && !result.rawClaimToken().isBlank()) {
            authCookieService.attachOnboardingClaimCookie(httpResponse, result.rawClaimToken());
        }
        var response = result.response();
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    @PostMapping("/registrations")
    public ResponseEntity<APIResponse<OnboardingRegistrationDetailResponseDto>> createRegistration(
            @Valid @RequestBody CreateOnboardingRegistrationRequestDto request,
            HttpServletResponse httpResponse) {
        var response = onboardingService.createRegistration(request);
        if (response.getData() != null && response.getData().getClaimToken() != null) {
            authCookieService.attachOnboardingClaimCookie(httpResponse, response.getData().getClaimToken());
        }
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    @PostMapping("/registrations/{id}/payment-order")
    public ResponseEntity<APIResponse<RazorpayOrderResponseDto>> createPaymentOrder(
            @PathVariable("id") UUID registrationId,
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreatePaymentOrderRequestDto request) {
        var response = onboardingService.createPaymentOrder(registrationId, request, idempotencyKey);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    @GetMapping("/registrations/{id}/status")
    public ResponseEntity<APIResponse<OnboardingProvisioningStatusResponseDto>> getProvisioningStatus(
            @PathVariable("id") UUID registrationId) {
        var response = onboardingService.getProvisioningStatus(registrationId);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    @PostMapping("/registrations/{id}/retry-provisioning")
    public ResponseEntity<APIResponse<OnboardingProvisioningStatusResponseDto>> retryProvisioning(
            @PathVariable("id") UUID registrationId) {
        var response = onboardingService.retryInfrastructureProvisioning(registrationId);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }

    @PostMapping("/registrations/{id}/claim-session")
    public ResponseEntity<APIResponse<AuthSessionResponseDto>> claimOnboardingSession(
            @PathVariable("id") UUID registrationId,
            @RequestBody(required = false) ClaimOnboardingSessionRequestDto request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String rawClaimToken = authCookieService.extractCookieValue(httpRequest, AuthCookieService.ONBOARDING_CLAIM_COOKIE);
        if ((rawClaimToken == null || rawClaimToken.isBlank()) && request != null) {
            rawClaimToken = request.getClaimToken();
        }

        OnboardingService.ClaimedSessionResult result = onboardingService.claimOnboardingSession(registrationId, rawClaimToken);
        authCookieService.attachAuthCookies(
                httpResponse,
                result.accessToken(),
                jwtTokenProvider.getAccessTokenValiditySeconds(),
                result.refreshToken(),
                refreshTokenService.getRefreshTokenValiditySeconds());
        authCookieService.clearOnboardingClaimCookie(httpResponse);

        var response = result.response();
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }
}
