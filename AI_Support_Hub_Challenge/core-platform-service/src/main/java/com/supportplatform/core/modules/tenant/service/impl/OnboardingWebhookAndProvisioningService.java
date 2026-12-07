package com.supportplatform.core.modules.tenant.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.entity.PaymentTransactionEntity;
import com.supportplatform.core.modules.billing.entity.ProcessedWebhookEventEntity;
import com.supportplatform.core.modules.billing.repository.PaymentTransactionRepository;
import com.supportplatform.core.modules.billing.repository.ProcessedWebhookEventRepository;
import com.supportplatform.core.modules.billing.service.RazorpayGatewayClient;
import com.supportplatform.core.modules.billing.util.RazorpaySignatureVerifier;
import com.supportplatform.core.modules.tenant.dto.response.OnboardingProvisioningStatusResponseDto;
import com.supportplatform.core.modules.tenant.entity.OnboardingRegistrationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantProvisioningSagaLogEntity;
import com.supportplatform.core.modules.tenant.repository.OnboardingRegistrationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import com.supportplatform.core.modules.tenant.saga.TenantProvisioningSagaOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Single-Responsibility Collaborator for Razorpay Webhook Verification,
 * S2S Order Reconciliation, Provisioning Status Projection, and Saga Retries.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OnboardingWebhookAndProvisioningService {

    private final OnboardingRegistrationRepository registrationRepository;
    private final PaymentTransactionRepository paymentRepository;
    private final ProcessedWebhookEventRepository webhookEventRepository;
    private final TenantProvisioningSagaLogRepository sagaLogRepository;
    private final RazorpayGatewayClient razorpayGatewayClient;
    private final TenantProvisioningSagaOrchestrator sagaOrchestrator;
    private final ObjectMapper objectMapper;

    public APIResponse<OnboardingProvisioningStatusResponseDto> processRazorpayWebhook(
            String rawPayload,
            String signatureHeader,
            String eventIdHeader) {
        boolean validWithWebhookSecret = RazorpaySignatureVerifier.verifyWebhookSignature(
                rawPayload, signatureHeader, razorpayGatewayClient.getWebhookSecret());
        boolean validWithKeySecret = RazorpaySignatureVerifier.verifyWebhookSignature(
                rawPayload, signatureHeader, razorpayGatewayClient.getKeySecret());

        if (!validWithWebhookSecret && !validWithKeySecret) {
            throw new ApiException("Invalid Razorpay webhook HMAC-SHA256 signature.", HttpStatus.UNAUTHORIZED);
        }

        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            String eventType = root.path("event").asText("payment.captured");
            JsonNode paymentEntity = root.path("payload").path("payment").path("entity");

            String razorpayOrderId = paymentEntity.path("order_id").asText();
            String razorpayPaymentId = paymentEntity.path("id").asText();
            long capturedAmountPaise = paymentEntity.path("amount").asLong();
            String currency = paymentEntity.path("currency").asText("INR");
            String status = paymentEntity.path("status").asText();

            String eventId = (eventIdHeader != null && !eventIdHeader.isBlank())
                    ? eventIdHeader.trim()
                    : "evt_" + razorpayOrderId + "_" + razorpayPaymentId;

            if (webhookEventRepository.existsByEventId(eventId)) {
                log.info("Ignoring duplicate Razorpay webhook eventId={}", eventId);
                PaymentTransactionEntity tx = paymentRepository.findByRazorpayOrderId(razorpayOrderId)
                        .orElseThrow(() -> new ApiException("Order not found: " + razorpayOrderId, HttpStatus.NOT_FOUND));
                return getProvisioningStatus(tx.getRegistrationId());
            }

            if (!"captured".equalsIgnoreCase(status) || !"INR".equalsIgnoreCase(currency)) {
                throw new ApiException("Webhook payment is not in captured INR state.", HttpStatus.BAD_REQUEST);
            }

            PaymentTransactionEntity tx = paymentRepository.findByRazorpayOrderId(razorpayOrderId)
                    .orElseThrow(() -> new ApiException("Unknown Razorpay order_id: " + razorpayOrderId, HttpStatus.NOT_FOUND));

            if (capturedAmountPaise != tx.getExpectedAmountPaise()) {
                throw new ApiException("Tampered payment amount detected: expected=" + tx.getExpectedAmountPaise()
                        + ", actual=" + capturedAmountPaise, HttpStatus.BAD_REQUEST);
            }

            webhookEventRepository.save(ProcessedWebhookEventEntity.builder()
                    .id(UUID.randomUUID())
                    .eventId(eventId)
                    .eventType(eventType)
                    .razorpayOrderId(razorpayOrderId)
                    .build());

            sagaOrchestrator.executeFullOnboardingSaga(
                    tx.getRegistrationId(),
                    razorpayOrderId,
                    razorpayPaymentId,
                    signatureHeader,
                    capturedAmountPaise,
                    "RAZORPAY_WEBHOOK"
            );

            return getProvisioningStatus(tx.getRegistrationId());
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception e) {
            log.error("Failed processing Razorpay webhook", e);
            throw new ApiException("Failed to process Razorpay webhook: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        }
    }

    public APIResponse<OnboardingProvisioningStatusResponseDto> simulateWebhookInDevMode(UUID registrationId) {
        if (!razorpayGatewayClient.isSimulationMode()) {
            throw new ApiException("Sandbox webhook simulation is disabled when live Razorpay keys are configured.",
                    HttpStatus.FORBIDDEN);
        }

        PaymentTransactionEntity tx = paymentRepository.findFirstByRegistrationIdOrderByCreatedAtDesc(registrationId)
                .orElseThrow(() -> new ApiException("No active payment order found for registration.", HttpStatus.NOT_FOUND));

        String simulatedPaymentId = "pay_sim_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        String eventId = "evt_sim_" + tx.getRazorpayOrderId();
        String webhookPayload = """
            {
              "event": "payment.captured",
              "payload": {
                "payment": {
                  "entity": {
                    "id": "%s",
                    "order_id": "%s",
                    "amount": %d,
                    "currency": "INR",
                    "status": "captured"
                  }
                }
              }
            }
            """.formatted(simulatedPaymentId, tx.getRazorpayOrderId(), tx.getExpectedAmountPaise());

        String validHmacSignature = RazorpaySignatureVerifier.computeHmacSha256Hex(
                webhookPayload, razorpayGatewayClient.getWebhookSecret());

        return processRazorpayWebhook(webhookPayload, validHmacSignature, eventId);
    }

    public APIResponse<OnboardingProvisioningStatusResponseDto> getProvisioningStatus(UUID registrationId) {
        registrationRepository.findById(registrationId)
                .orElseThrow(() -> new ApiException("Onboarding registration not found.", HttpStatus.NOT_FOUND));

        var txOpt = paymentRepository.findFirstByRegistrationIdOrderByCreatedAtDesc(registrationId);

        // Server-to-Server Order Reconciliation fallback if webhook is delayed in live mode
        if (txOpt.isPresent() && "CREATED".equals(txOpt.get().getStatus()) && !razorpayGatewayClient.isSimulationMode()) {
            PaymentTransactionEntity tx = txOpt.get();
            var s2sVerifiedOpt = razorpayGatewayClient.fetchCapturedPaymentFromRazorpayServer(tx.getRazorpayOrderId());
            if (s2sVerifiedOpt.isPresent()) {
                var verified = s2sVerifiedOpt.get();
                if (verified.amountPaise() == tx.getExpectedAmountPaise()) {
                    sagaOrchestrator.executeFullOnboardingSaga(
                            registrationId,
                            verified.orderId(),
                            verified.paymentId(),
                            "S2S_PULL_VERIFIED",
                            verified.amountPaise(),
                            "RAZORPAY_S2S_ORDER_PULL"
                    );
                }
            }
        }

        OnboardingRegistrationEntity refreshedReg = registrationRepository.findById(registrationId).orElseThrow();
        var refreshedTxOpt = paymentRepository.findFirstByRegistrationIdOrderByCreatedAtDesc(registrationId);
        var sagaOpt = sagaLogRepository.findByRegistrationId(registrationId);

        OnboardingProvisioningStatusResponseDto statusDto = OnboardingProvisioningStatusResponseDto.builder()
                .registrationId(refreshedReg.getId())
                .organizationId(refreshedReg.getOrganizationId())
                .organizationName(refreshedReg.getOrganizationName())
                .tenantKey(refreshedReg.getTenantKey())
                .tenantSchema(refreshedReg.getTenantSchema())
                .registrationStatus(refreshedReg.getStatus())
                .paymentStatus(refreshedTxOpt.map(PaymentTransactionEntity::getStatus).orElse("UNINITIATED"))
                .razorpayOrderId(refreshedTxOpt.map(PaymentTransactionEntity::getRazorpayOrderId).orElse(null))
                .razorpayPaymentId(refreshedTxOpt.map(PaymentTransactionEntity::getRazorpayPaymentId).orElse(null))
                .verifiedVia(refreshedTxOpt.map(PaymentTransactionEntity::getVerifiedVia).orElse(null))
                .expectedAmountPaise(refreshedReg.getExpectedAmountPaise())
                .grantedTotalCredits(refreshedReg.getExpectedTotalCredits())
                .sagaStatus(sagaOpt.map(TenantProvisioningSagaLogEntity::getSagaStatus).orElse("AWAITING_PAYMENT_WEBHOOK"))
                .currentStep(sagaOpt.map(TenantProvisioningSagaLogEntity::getCurrentStep).orElse("AWAITING_PAYMENT_WEBHOOK"))
                .paymentAndWalletCommitted(sagaOpt.map(TenantProvisioningSagaLogEntity::getPaymentAndWalletCommitted).orElse(false))
                .coreSchemaReady(sagaOpt.map(TenantProvisioningSagaLogEntity::getCoreSchemaReady).orElse(false))
                .aiSchemaReady(sagaOpt.map(TenantProvisioningSagaLogEntity::getAiSchemaReady).orElse(false))
                .integrationSchemaReady(sagaOpt.map(TenantProvisioningSagaLogEntity::getIntegrationSchemaReady).orElse(false))
                .retryCount(sagaOpt.map(TenantProvisioningSagaLogEntity::getRetryCount).orElse(0))
                .lastError(sagaOpt.map(TenantProvisioningSagaLogEntity::getLastError).orElse(null))
                .readyForAutoLogin("ACTIVE".equals(refreshedReg.getStatus()) && refreshedReg.getSessionClaimedAt() == null)
                .build();

        return Response.ok(new ApiSuccess<>("Provisioning status retrieved.", HttpStatus.OK, statusDto));
    }

    public APIResponse<OnboardingProvisioningStatusResponseDto> retryInfrastructureProvisioning(UUID registrationId) {
        var sagaOpt = sagaLogRepository.findByRegistrationId(registrationId);
        if (sagaOpt.isEmpty() || !Boolean.TRUE.equals(sagaOpt.get().getPaymentAndWalletCommitted())) {
            throw new ApiException("Cannot retry infrastructure provisioning before payment is verified.", HttpStatus.BAD_REQUEST);
        }
        sagaOrchestrator.executePhaseBDataPlaneProvisioning(registrationId);
        return getProvisioningStatus(registrationId);
    }
}
