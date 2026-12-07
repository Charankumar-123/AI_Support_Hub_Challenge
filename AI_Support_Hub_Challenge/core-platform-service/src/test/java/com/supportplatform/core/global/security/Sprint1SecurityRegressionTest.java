package com.supportplatform.core.global.security;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.service.RazorpayGatewayClient;
import com.supportplatform.core.modules.omnichannel.controller.OmnichannelInternalController;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.RecordStreamedVoiceTurnRequestDto;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class Sprint1SecurityRegressionTest {

    @Test
    void productionSecurityGuardBlocksDefaultSecretsAndOtpPreviewInProd() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        prodEnv.setActiveProfiles("prod");

        ProductionSecurityGuard defaultJwtGuard = new ProductionSecurityGuard(
                prodEnv,
                "ai-support-hub-enterprise-zero-trust-signing-key-2026-secret-256bit",
                "unique-prod-gateway-secret-value-987654",
                false
        );
        assertThrows(IllegalStateException.class, defaultJwtGuard::validateProductionSecrets);

        ProductionSecurityGuard otpPreviewGuard = new ProductionSecurityGuard(
                prodEnv,
                "unique-prod-jwt-signing-secret-that-is-over-32-chars",
                "unique-prod-gateway-secret-value-987654",
                true
        );
        assertThrows(IllegalStateException.class, otpPreviewGuard::validateProductionSecrets);

        ProductionSecurityGuard validProdGuard = new ProductionSecurityGuard(
                prodEnv,
                "unique-prod-jwt-signing-secret-that-is-over-32-chars",
                "unique-prod-gateway-secret-value-987654",
                false
        );
        validProdGuard.validateProductionSecrets();
    }

    @Test
    void razorpayClientDefaultsToSimulationModeWhenCredentialsBlank() {
        RazorpayGatewayClient client = new RazorpayGatewayClient("", "", "");
        assertTrue(client.isSimulationMode());
    }

    @Test
    void internalRecordTurnControllerRejectsMissingOrInvalidGatewaySecret() {
        OmnichannelOrchestrationService svc = mock(OmnichannelOrchestrationService.class);
        OmnichannelInternalController controller = new OmnichannelInternalController(svc);
        ReflectionTestUtils.setField(controller, "gatewaySharedSecret", "expected-secret-123");

        RecordStreamedVoiceTurnRequestDto req = RecordStreamedVoiceTurnRequestDto.builder()
                .senderHandle("caller-1")
                .customerMessage("Hello")
                .aiReply("Hi there")
                .build();

        ApiException missingEx = assertThrows(ApiException.class,
                () -> controller.recordStreamedVoiceTurn("eoxys", null, req));
        assertEquals(HttpStatus.FORBIDDEN, missingEx.getHttpStatus());

        ApiException wrongEx = assertThrows(ApiException.class,
                () -> controller.recordStreamedVoiceTurn("eoxys", "wrong-secret", req));
        assertEquals(HttpStatus.FORBIDDEN, wrongEx.getHttpStatus());
    }
}
