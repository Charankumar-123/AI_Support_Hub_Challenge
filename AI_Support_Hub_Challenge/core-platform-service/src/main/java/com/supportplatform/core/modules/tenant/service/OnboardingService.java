package com.supportplatform.core.modules.tenant.service;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.modules.billing.dto.response.PricingCatalogResponseDto;
import com.supportplatform.core.modules.billing.dto.response.RazorpayOrderResponseDto;
import com.supportplatform.core.modules.iam.dto.response.AuthSessionResponseDto;
import com.supportplatform.core.modules.tenant.dto.request.CreateCheckoutSessionRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreateOnboardingRegistrationRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreatePaymentOrderRequestDto;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingProvisioningStatusResponseDto;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingRegistrationDetailResponseDto;
import com.supportplatform.core.modules.tenant.dto.response.TenantKeyAvailabilityResponseDto;

import java.util.UUID;

public interface OnboardingService {

    APIResponse<PricingCatalogResponseDto> getPricingCatalog();

    APIResponse<TenantKeyAvailabilityResponseDto> checkTenantKeyAvailability(String rawKey);

    CheckoutSessionResult createCheckoutSession(
            CreateCheckoutSessionRequestDto request,
            String idempotencyKey);

    APIResponse<OnboardingRegistrationDetailResponseDto> createRegistration(CreateOnboardingRegistrationRequestDto request);

    APIResponse<RazorpayOrderResponseDto> createPaymentOrder(
            UUID registrationId,
            CreatePaymentOrderRequestDto request,
            String idempotencyKey);

    APIResponse<OnboardingProvisioningStatusResponseDto> processRazorpayWebhook(
            String rawPayload,
            String signatureHeader,
            String eventIdHeader);

    APIResponse<OnboardingProvisioningStatusResponseDto> simulateWebhookInDevMode(UUID registrationId);

    APIResponse<OnboardingProvisioningStatusResponseDto> getProvisioningStatus(UUID registrationId);

    APIResponse<OnboardingProvisioningStatusResponseDto> retryInfrastructureProvisioning(UUID registrationId);

    ClaimedSessionResult claimOnboardingSession(
            UUID registrationId,
            String rawClaimToken);

    record CheckoutSessionResult(APIResponse<RazorpayOrderResponseDto> response, String rawClaimToken) {
    }

    record ClaimedSessionResult(APIResponse<AuthSessionResponseDto> response, String accessToken, String refreshToken) {
    }
}
