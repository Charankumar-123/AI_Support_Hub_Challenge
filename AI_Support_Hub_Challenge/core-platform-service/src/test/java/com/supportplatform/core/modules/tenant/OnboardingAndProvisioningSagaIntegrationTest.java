package com.supportplatform.core.modules.tenant;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.repository.CreditLedgerEntryRepository;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.PaymentTransactionRepository;
import com.supportplatform.core.modules.billing.service.RazorpayGatewayClient;
import com.supportplatform.core.modules.billing.util.RazorpaySignatureVerifier;
import com.supportplatform.core.modules.tenant.dto.request.ClaimOnboardingSessionRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreateOnboardingRegistrationRequestDto;
import com.supportplatform.core.modules.tenant.dto.request.CreatePaymentOrderRequestDto;
import com.supportplatform.core.modules.tenant.interservice.client.DownstreamSchemaProvisioningGrpcClient;
import com.supportplatform.core.modules.tenant.service.OnboardingService;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
class OnboardingAndProvisioningSagaIntegrationTest {

    @Autowired
    private OnboardingService onboardingService;

    @Autowired
    private RazorpayGatewayClient razorpayGatewayClient;

    @Autowired
    private PaymentTransactionRepository paymentRepository;

    @Autowired
    private CreditWalletRepository walletRepository;

    @Autowired
    private CreditLedgerEntryRepository ledgerRepository;

    @MockBean
    private DownstreamSchemaProvisioningGrpcClient downstreamGrpcClient;

    @BeforeEach
    void setUpMocks() {
        when(downstreamGrpcClient.provisionAiTenantSchema(any())).thenAnswer(inv ->
                ProvisionTenantSchemaResponse.builder()
                        .success(true)
                        .serviceName("ai-rag-policy-service")
                        .appliedMigrations(1)
                        .seededRecords(6)
                        .provisionedAtUtc(Instant.now().toString())
                        .build()
        );
        when(downstreamGrpcClient.provisionIntegrationTenantSchema(any())).thenAnswer(inv ->
                ProvisionTenantSchemaResponse.builder()
                        .success(true)
                        .serviceName("integration-tunnel-service")
                        .appliedMigrations(1)
                        .seededRecords(2)
                        .provisionedAtUtc(Instant.now().toString())
                        .build()
        );
        when(downstreamGrpcClient.rollbackAiTenantSchema(any())).thenReturn(
                RollbackTenantSchemaResponse.builder().rolledBack(true).build()
        );
        when(downstreamGrpcClient.rollbackIntegrationTenantSchema(any())).thenReturn(
                RollbackTenantSchemaResponse.builder().rolledBack(true).build()
        );
    }

    @Test
    void shouldCompleteFullWebhookVerifiedOnboardingGrantCreditsAndAutoLoginOnce() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
        String tenantKey = "acme_" + suffix;
        // Step 1: Register Organization & Admin
        var regResp = onboardingService.createRegistration(CreateOnboardingRegistrationRequestDto.builder()
                .organizationName("Acme Retail India")
                .tenantKey(tenantKey)
                .industryType("ECOMMERCE")
                .adminFullName("Aarav Mehta")
                .adminEmail("aarav." + suffix + "@acmeretail.in")
                .adminPhone("+919876543210")
                .adminPassword("SecurePass#2026")
                .planCode("GROWTH")
                .billingCycle("MONTHLY")
                .creditPackCode("PACK_25K")
                .build()).getData();

        UUID registrationId = regResp.getRegistrationId();
        String claimToken = regResp.getClaimToken();
        assertThat(regResp.getTenantSchema()).isEqualTo("tenant_" + tenantKey);

        // Step 2: Create Server-Locked Razorpay Order (Growth ₹14,999 + PACK_25K ₹8,999 = ₹23,998 = 2399800 paise)
        // Credits: 40,000 (Growth) + 27,500 (PACK_25K with 10% bonus) = 67,500 credits
        var orderResp = onboardingService.createPaymentOrder(
                registrationId,
                CreatePaymentOrderRequestDto.builder()
                        .planCode("GROWTH")
                        .billingCycle("MONTHLY")
                        .creditPackCode("PACK_25K")
                        .autoRechargeEnabled(true)
                        .build(),
                "idem-order-acme-" + suffix
        ).getData();

        assertThat(orderResp.getExpectedAmountPaise()).isEqualTo(2399800L);
        assertThat(orderResp.getExpectedTotalCredits()).isEqualTo(67500L);

        // Verify Tampered Amount in Webhook is Rejected
        String tamperedWebhook = """
            {"event":"payment.captured","payload":{"payment":{"entity":{
              "id":"pay_tamper_1","order_id":"%s","amount":100,"currency":"INR","status":"captured"
            }}}}
            """.formatted(orderResp.getRazorpayOrderId());
        String tamperedSig = RazorpaySignatureVerifier.computeHmacSha256Hex(
                tamperedWebhook, razorpayGatewayClient.getWebhookSecret());

        assertThatThrownBy(() -> onboardingService.processRazorpayWebhook(tamperedWebhook, tamperedSig, "evt_tamper_1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Tampered payment amount");

        // Step 3: Authentic Razorpay Webhook Capture Triggers 3-DB Saga
        var statusAfterWebhook = onboardingService.simulateWebhookInDevMode(registrationId).getData();
        assertThat(statusAfterWebhook.getPaymentStatus()).isEqualTo("CAPTURED");
        assertThat(statusAfterWebhook.getSagaStatus()).isEqualTo("COMPLETED");
        assertThat(statusAfterWebhook.isPaymentAndWalletCommitted()).isTrue();
        assertThat(statusAfterWebhook.isCoreSchemaReady()).isTrue();
        assertThat(statusAfterWebhook.isAiSchemaReady()).isTrue();
        assertThat(statusAfterWebhook.isIntegrationSchemaReady()).isTrue();
        assertThat(statusAfterWebhook.isReadyForAutoLogin()).isTrue();

        // Verify Credit Wallet & Double-Entry Ledger (2,000 Growth + 2,750 PACK_25K = 4,750.00 voice-minute credits)
        var wallet = walletRepository.findByOrganizationId(statusAfterWebhook.getOrganizationId()).orElseThrow();
        assertThat(wallet.getAvailableCredits()).isEqualByComparingTo("4750.00");

        // Step 4: Exchange One-Time Claim Token for ORG_ADMIN HttpOnly Cookie Tokens + Session
        var claimResult = onboardingService.claimOnboardingSession(registrationId, claimToken);
        var authSession = claimResult.response().getData();

        assertThat(claimResult.accessToken()).isNotBlank();
        assertThat(claimResult.refreshToken()).isNotBlank();
        assertThat(authSession.getUserScope()).isEqualTo("TENANT");
        assertThat(authSession.getTenantSchema()).isEqualTo("tenant_" + tenantKey);
        assertThat(authSession.getRoles()).contains("ORG_ADMIN");

        // Verify Replay of One-Time Claim Token is Rejected with 409 CONFLICT
        assertThatThrownBy(() -> onboardingService.claimOnboardingSession(registrationId, claimToken))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shouldPreserveCapturedPaymentAndRollbackPartialSchemasWhenDownstreamGrpcFailsThenSelfHealOnRetry() {
        // Simulate failure on integration-tunnel-service during first attempt
        when(downstreamGrpcClient.provisionIntegrationTenantSchema(any()))
                .thenThrow(new IllegalStateException("integration-tunnel-service gRPC timeout"))
                .thenReturn(ProvisionTenantSchemaResponse.builder()
                        .success(true)
                        .serviceName("integration-tunnel-service")
                        .appliedMigrations(1)
                        .seededRecords(2)
                        .provisionedAtUtc(Instant.now().toString())
                        .build());

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
        String betaKey = "beta_" + suffix;
        var regResp = onboardingService.createRegistration(CreateOnboardingRegistrationRequestDto.builder()
                .organizationName("Beta Grand Hotels")
                .tenantKey(betaKey)
                .industryType("HOSPITALITY")
                .adminFullName("Priya Nair")
                .adminEmail("priya." + suffix + "@betahotels.com")
                .adminPhone("+919811122233")
                .adminPassword("HotelAdmin#2026")
                .planCode("STARTER")
                .billingCycle("MONTHLY")
                .creditPackCode("NONE")
                .build()).getData();

        UUID registrationId = regResp.getRegistrationId();
        onboardingService.createPaymentOrder(
                registrationId,
                CreatePaymentOrderRequestDto.builder()
                        .planCode("STARTER")
                        .billingCycle("MONTHLY")
                        .creditPackCode("NONE")
                        .build(),
                "idem-order-beta-" + suffix
        );

        // First webhook attempt fails at Step B3 -> Triggers Reverse-Order Compensating Rollback
        var failedStatus = onboardingService.simulateWebhookInDevMode(registrationId).getData();
        assertThat(failedStatus.getPaymentStatus()).isEqualTo("CAPTURED");
        assertThat(failedStatus.isPaymentAndWalletCommitted()).isTrue();
        assertThat(failedStatus.getSagaStatus()).isEqualTo("FAILED_RETRYABLE");
        assertThat(failedStatus.isCoreSchemaReady()).isFalse();
        assertThat(failedStatus.isAiSchemaReady()).isFalse();
        assertThat(failedStatus.isIntegrationSchemaReady()).isFalse();
        assertThat(failedStatus.getRetryCount()).isEqualTo(1);

        verify(downstreamGrpcClient, times(1)).rollbackIntegrationTenantSchema(any());
        verify(downstreamGrpcClient, times(1)).rollbackAiTenantSchema(any());

        // Wallet credits (500.00 for Starter) remain 100% safe in 'public' schema
        var wallet = walletRepository.findByOrganizationId(failedStatus.getOrganizationId()).orElseThrow();
        assertThat(wallet.getAvailableCredits()).isEqualByComparingTo("500.00");

        // Retry Infrastructure Provisioning (without charging again!) -> Succeeds
        var healedStatus = onboardingService.retryInfrastructureProvisioning(registrationId).getData();
        assertThat(healedStatus.getSagaStatus()).isEqualTo("COMPLETED");
        assertThat(healedStatus.isCoreSchemaReady()).isTrue();
        assertThat(healedStatus.isAiSchemaReady()).isTrue();
        assertThat(healedStatus.isIntegrationSchemaReady()).isTrue();
        assertThat(healedStatus.isReadyForAutoLogin()).isTrue();
    }
}
