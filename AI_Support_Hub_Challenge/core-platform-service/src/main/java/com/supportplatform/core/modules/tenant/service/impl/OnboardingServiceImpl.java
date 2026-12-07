package com.supportplatform.core.modules.tenant.service.impl;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.util.TenantIdentifierValidator;
import com.supportplatform.core.modules.billing.dto.response.PricingCatalogResponseDto;
import com.supportplatform.core.modules.billing.dto.response.RazorpayOrderResponseDto;
import com.supportplatform.core.modules.billing.entity.PaymentTransactionEntity;
import com.supportplatform.core.modules.billing.repository.PaymentTransactionRepository;
import com.supportplatform.core.modules.billing.service.RazorpayGatewayClient;
import com.supportplatform.core.modules.tenant.dto.request.CreateCheckoutSessionRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreateOnboardingRegistrationRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreatePaymentOrderRequestDto;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingProvisioningStatusResponseDto;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingRegistrationDetailResponseDto;
import com.supportplatform.core.modules.tenant.dto.response.TenantKeyAvailabilityResponseDto;
import com.supportplatform.core.modules.tenant.entity.OnboardingRegistrationEntity;
import com.supportplatform.core.modules.tenant.repository.OnboardingRegistrationRepository;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.service.OnboardingService;
import com.supportplatform.core.modules.tenant.service.impl.OnboardingPricingCalculator.AuthoritativePricingQuote;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

/**
 * Facade Service for Tenant Onboarding Lifecycle.
 * Delegates pricing quotes, webhook/provisioning orchestration, and one-time session claiming
 * to dedicated single-responsibility collaborators.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OnboardingServiceImpl implements OnboardingService {

    private final OrganizationRepository organizationRepository;
    private final OnboardingRegistrationRepository registrationRepository;
    private final PaymentTransactionRepository paymentRepository;
    private final RazorpayGatewayClient razorpayGatewayClient;
    private final PasswordEncoder passwordEncoder;
    private final OnboardingPricingCalculator pricingCalculator;
    private final OnboardingWebhookAndProvisioningService webhookAndProvisioningService;
    private final OnboardingSessionClaimService sessionClaimService;

    @Override
    @Transactional(readOnly = true)
    public APIResponse<PricingCatalogResponseDto> getPricingCatalog() {
        return Response.ok(new ApiSuccess<>(
                "Pricing catalog loaded successfully.", HttpStatus.OK, pricingCalculator.loadPricingCatalog()));
    }

    @Override
    @Transactional(readOnly = true)
    public APIResponse<TenantKeyAvailabilityResponseDto> checkTenantKeyAvailability(String rawKey) {
        String normalizedKey = TenantIdentifierValidator.normalizeAndValidateTenantKey(rawKey);
        String targetSchema = TenantIdentifierValidator.toTenantSchemaName(normalizedKey);
        boolean available = isTenantKeyAvailable(normalizedKey);

        TenantKeyAvailabilityResponseDto dto = TenantKeyAvailabilityResponseDto.builder()
                .requestedKey(rawKey)
                .normalizedTenantKey(normalizedKey)
                .targetTenantSchema(targetSchema)
                .available(available)
                .message(available
                        ? "Tenant key '" + normalizedKey + "' (" + targetSchema + ") is available."
                        : "Tenant key '" + normalizedKey + "' is already reserved or active.")
                .build();
        return Response.ok(new ApiSuccess<>(dto.getMessage(), HttpStatus.OK, dto));
    }

    @Override
    @Transactional
    public CheckoutSessionResult createCheckoutSession(CreateCheckoutSessionRequestDto req, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException("X-Idempotency-Key header is required for checkout session creation.", HttpStatus.BAD_REQUEST);
        }

        var existingTxOpt = paymentRepository.findByIdempotencyKey(idempotencyKey.trim());
        if (existingTxOpt.isPresent()) {
            PaymentTransactionEntity existingTx = existingTxOpt.get();
            OnboardingRegistrationEntity existingReg = registrationRepository.findById(existingTx.getRegistrationId())
                    .orElseThrow(() -> new ApiException("Registration not found for idempotency key.", HttpStatus.NOT_FOUND));
            return new CheckoutSessionResult(
                    Response.ok(new ApiSuccess<>("Reused idempotent checkout session.", HttpStatus.OK, toOrderResponseDto(existingReg, existingTx))),
                    null);
        }

        String normalizedKey = TenantIdentifierValidator.normalizeAndValidateTenantKey(req.getTenantKey());
        ensureTenantKeyAvailable(normalizedKey);

        AuthoritativePricingQuote quote = pricingCalculator.calculateQuote(
                req.getPlanCode(), req.getBillingCycle(), req.getCreditPackCode(), true);

        String rawClaimToken = sessionClaimService.generateRawClaimToken();
        UUID registrationId = UUID.randomUUID();
        OnboardingRegistrationEntity reg = OnboardingRegistrationEntity.builder()
                .id(registrationId)
                .organizationName(req.getOrganizationName().trim())
                .tenantKey(normalizedKey)
                .tenantSchema(TenantIdentifierValidator.toTenantSchemaName(normalizedKey))
                .industryType(req.getIndustryType().trim().toUpperCase())
                .defaultTimezone(defaultOr(req.getDefaultTimezone(), "Asia/Kolkata"))
                .defaultLanguage(defaultOr(req.getDefaultLanguage(), "en"))
                .adminFullName(req.getAdminFullName().trim())
                .adminEmail(req.getAdminEmail().trim().toLowerCase())
                .adminPhone(req.getAdminPhone().trim())
                .adminPasswordHash(passwordEncoder.encode(req.getAdminPassword()))
                .planCode(quote.plan().getPlanCode())
                .billingCycle(quote.billingCycle())
                .creditPackCode(quote.pack().getPackCode())
                .autoRechargeEnabled(req.getAutoRechargeEnabled() != null ? req.getAutoRechargeEnabled() : true)
                .autoRechargeThreshold(req.getAutoRechargeThreshold() != null && req.getAutoRechargeThreshold() >= 500 ? req.getAutoRechargeThreshold() : 2000L)
                .autoRechargeAmount(req.getAutoRechargeAmount() != null && req.getAutoRechargeAmount() >= 5000 ? req.getAutoRechargeAmount() : 27500L)
                .expectedAmountPaise(quote.expectedAmountPaise())
                .expectedPlanCredits(quote.expectedPlanCredits())
                .expectedTopUpCredits(quote.expectedTopUpCredits())
                .expectedTotalCredits(quote.expectedTotalCredits())
                .status("PENDING_PAYMENT")
                .claimTokenHash(sessionClaimService.sha256Hex(rawClaimToken))
                .expiresAt(Instant.now().plus(30, ChronoUnit.MINUTES))
                .build();
        registrationRepository.save(reg);

        PaymentTransactionEntity paymentTx = createAndPersistOrder(reg, quote, idempotencyKey.trim());
        log.info("Created single-shot checkout session: registrationId={}, tenantKey={}, orderId={}, expectedAmountPaise={}",
                registrationId, normalizedKey, paymentTx.getRazorpayOrderId(), quote.expectedAmountPaise());

        return new CheckoutSessionResult(
                Response.ok(new ApiSuccess<>("Checkout session created with server-locked pricing.", HttpStatus.CREATED,
                        toOrderResponseDto(reg, paymentTx))),
                rawClaimToken);
    }

    @Override
    @Transactional
    public APIResponse<OnboardingRegistrationDetailResponseDto> createRegistration(CreateOnboardingRegistrationRequestDto req) {
        String normalizedKey = TenantIdentifierValidator.normalizeAndValidateTenantKey(req.getTenantKey());
        ensureTenantKeyAvailable(normalizedKey);

        AuthoritativePricingQuote quote = pricingCalculator.calculateQuote(
                req.getPlanCode(), req.getBillingCycle(), req.getCreditPackCode(), false);

        String rawClaimToken = sessionClaimService.generateRawClaimToken();
        Instant expiresAt = Instant.now().plus(30, ChronoUnit.MINUTES);

        OnboardingRegistrationEntity reg = OnboardingRegistrationEntity.builder()
                .id(UUID.randomUUID())
                .organizationName(req.getOrganizationName().trim())
                .tenantKey(normalizedKey)
                .tenantSchema(TenantIdentifierValidator.toTenantSchemaName(normalizedKey))
                .industryType(req.getIndustryType().trim().toUpperCase())
                .defaultTimezone(defaultOr(req.getDefaultTimezone(), "Asia/Kolkata"))
                .defaultLanguage(defaultOr(req.getDefaultLanguage(), "en"))
                .adminFullName(req.getAdminFullName().trim())
                .adminEmail(req.getAdminEmail().trim().toLowerCase())
                .adminPhone(req.getAdminPhone().trim())
                .adminPasswordHash(passwordEncoder.encode(req.getAdminPassword()))
                .planCode(quote.plan().getPlanCode())
                .billingCycle(quote.billingCycle())
                .creditPackCode(quote.pack().getPackCode())
                .autoRechargeEnabled(true)
                .autoRechargeThreshold(2000L)
                .autoRechargeAmount(27500L)
                .expectedAmountPaise(quote.expectedAmountPaise())
                .expectedPlanCredits(quote.expectedPlanCredits())
                .expectedTopUpCredits(quote.expectedTopUpCredits())
                .expectedTotalCredits(quote.expectedTotalCredits())
                .status("PENDING_PAYMENT")
                .claimTokenHash(sessionClaimService.sha256Hex(rawClaimToken))
                .expiresAt(expiresAt)
                .build();
        registrationRepository.save(reg);
        log.info("Created onboarding registration id={}, tenantKey={}, expectedAmountPaise={}",
                reg.getId(), normalizedKey, quote.expectedAmountPaise());

        OnboardingRegistrationDetailResponseDto dto = OnboardingRegistrationDetailResponseDto.builder()
                .registrationId(reg.getId())
                .organizationName(reg.getOrganizationName())
                .tenantKey(reg.getTenantKey())
                .tenantSchema(reg.getTenantSchema())
                .industryType(reg.getIndustryType())
                .adminFullName(reg.getAdminFullName())
                .adminEmail(reg.getAdminEmail())
                .planCode(reg.getPlanCode())
                .billingCycle(reg.getBillingCycle())
                .creditPackCode(reg.getCreditPackCode())
                .expectedAmountPaise(reg.getExpectedAmountPaise())
                .expectedPlanCredits(reg.getExpectedPlanCredits())
                .expectedTopUpCredits(reg.getExpectedTopUpCredits())
                .expectedTotalCredits(reg.getExpectedTotalCredits())
                .status(reg.getStatus())
                .claimToken(rawClaimToken)
                .expiresAtUtc(expiresAt.toString())
                .build();
        return Response.ok(new ApiSuccess<>("Organization registration initialized.", HttpStatus.CREATED, dto));
    }

    @Override
    @Transactional
    public APIResponse<RazorpayOrderResponseDto> createPaymentOrder(
            UUID registrationId, CreatePaymentOrderRequestDto req, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException("X-Idempotency-Key header is required for payment order creation.", HttpStatus.BAD_REQUEST);
        }

        OnboardingRegistrationEntity reg = registrationRepository.findByIdForUpdate(registrationId)
                .orElseThrow(() -> new ApiException("Onboarding registration not found.", HttpStatus.NOT_FOUND));
        if (!"PENDING_PAYMENT".equals(reg.getStatus())) {
            throw new ApiException("Payment has already been processed for this registration (status=" + reg.getStatus() + ").",
                    HttpStatus.CONFLICT);
        }

        var existingTxOpt = paymentRepository.findByIdempotencyKey(idempotencyKey.trim());
        if (existingTxOpt.isPresent()) {
            return Response.ok(new ApiSuccess<>("Reused idempotent Razorpay order.", HttpStatus.OK,
                    toOrderResponseDto(reg, existingTxOpt.get())));
        }

        AuthoritativePricingQuote quote = pricingCalculator.calculateQuote(
                req.getPlanCode(), req.getBillingCycle(), req.getCreditPackCode(), false);

        reg.setPlanCode(quote.plan().getPlanCode());
        reg.setBillingCycle(quote.billingCycle());
        reg.setCreditPackCode(quote.pack().getPackCode());
        if (req.getAutoRechargeEnabled() != null) reg.setAutoRechargeEnabled(req.getAutoRechargeEnabled());
        if (req.getAutoRechargeThreshold() != null && req.getAutoRechargeThreshold() >= 500) {
            reg.setAutoRechargeThreshold(req.getAutoRechargeThreshold());
        }
        if (req.getAutoRechargeAmount() != null && req.getAutoRechargeAmount() >= 5000) {
            reg.setAutoRechargeAmount(req.getAutoRechargeAmount());
        }
        reg.setExpectedAmountPaise(quote.expectedAmountPaise());
        reg.setExpectedPlanCredits(quote.expectedPlanCredits());
        reg.setExpectedTopUpCredits(quote.expectedTopUpCredits());
        reg.setExpectedTotalCredits(quote.expectedTotalCredits());
        registrationRepository.save(reg);

        PaymentTransactionEntity paymentTx = createAndPersistOrder(reg, quote, idempotencyKey.trim());
        return Response.ok(new ApiSuccess<>("Razorpay order created with server-locked pricing.", HttpStatus.CREATED,
                toOrderResponseDto(reg, paymentTx)));
    }

    @Override
    public APIResponse<OnboardingProvisioningStatusResponseDto> processRazorpayWebhook(
            String rawPayload, String signatureHeader, String eventIdHeader) {
        return webhookAndProvisioningService.processRazorpayWebhook(rawPayload, signatureHeader, eventIdHeader);
    }

    @Override
    public APIResponse<OnboardingProvisioningStatusResponseDto> simulateWebhookInDevMode(UUID registrationId) {
        return webhookAndProvisioningService.simulateWebhookInDevMode(registrationId);
    }

    @Override
    public APIResponse<OnboardingProvisioningStatusResponseDto> getProvisioningStatus(UUID registrationId) {
        return webhookAndProvisioningService.getProvisioningStatus(registrationId);
    }

    @Override
    public APIResponse<OnboardingProvisioningStatusResponseDto> retryInfrastructureProvisioning(UUID registrationId) {
        return webhookAndProvisioningService.retryInfrastructureProvisioning(registrationId);
    }

    @Override
    public ClaimedSessionResult claimOnboardingSession(UUID registrationId, String rawClaimToken) {
        return sessionClaimService.claimOnboardingSession(registrationId, rawClaimToken);
    }

    private PaymentTransactionEntity createAndPersistOrder(
            OnboardingRegistrationEntity reg, AuthoritativePricingQuote quote, String idempotencyKey) {
        // Pass ONLY opaque reference IDs to Razorpay — zero PII or password hashes
        String razorpayOrderId = razorpayGatewayClient.createServerOrder(
                quote.expectedAmountPaise(),
                "INR",
                "rcpt_" + reg.getId().toString().substring(0, 8),
                Map.of(
                        "registrationId", reg.getId().toString(),
                        "tenantKey", reg.getTenantKey(),
                        "planCode", quote.plan().getPlanCode(),
                        "creditPackCode", quote.pack().getPackCode()
                )
        );
        return paymentRepository.save(PaymentTransactionEntity.builder()
                .id(UUID.randomUUID())
                .registrationId(reg.getId())
                .razorpayOrderId(razorpayOrderId)
                .expectedAmountPaise(quote.expectedAmountPaise())
                .currency("INR")
                .status("CREATED")
                .idempotencyKey(idempotencyKey)
                .build());
    }

    private boolean isTenantKeyAvailable(String normalizedKey) {
        return !organizationRepository.existsByTenantKey(normalizedKey)
                && registrationRepository.findActiveReservationsByTenantKey(normalizedKey, Instant.now()).isEmpty();
    }

    private void ensureTenantKeyAvailable(String normalizedKey) {
        if (!isTenantKeyAvailable(normalizedKey)) {
            throw new ApiException("Organization tenant key '" + normalizedKey + "' is already reserved.", HttpStatus.CONFLICT);
        }
    }

    private String defaultOr(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value : fallback;
    }

    private RazorpayOrderResponseDto toOrderResponseDto(OnboardingRegistrationEntity reg, PaymentTransactionEntity tx) {
        return RazorpayOrderResponseDto.builder()
                .registrationId(reg.getId())
                .razorpayOrderId(tx.getRazorpayOrderId())
                .razorpayKeyId(razorpayGatewayClient.getKeyId())
                .simulationModeEnabled(razorpayGatewayClient.isSimulationMode())
                .expectedAmountPaise(tx.getExpectedAmountPaise())
                .currency(tx.getCurrency())
                .planCode(reg.getPlanCode())
                .billingCycle(reg.getBillingCycle())
                .creditPackCode(reg.getCreditPackCode())
                .expectedPlanCredits(reg.getExpectedPlanCredits())
                .expectedTopUpCredits(reg.getExpectedTopUpCredits())
                .expectedTotalCredits(reg.getExpectedTotalCredits())
                .organizationName(reg.getOrganizationName())
                .adminEmail(reg.getAdminEmail())
                .adminPhone(reg.getAdminPhone())
                .build();
    }
}
