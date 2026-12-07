package com.supportplatform.voice.modules.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceSessionStateMachineSecurityTest {

    @Test
    void dtmfVerificationRejectsUnverifiedCodesAndOnlyVerifiesOnCoreApproval() {
        AtomicBoolean coreApproves = new AtomicBoolean(false);
        VoiceSessionStateMachine machine = new VoiceSessionStateMachine(
                new ObjectMapper(), "http://localhost:8081", "http://localhost:8082", "test-secret") {
            @Override
            protected boolean verifyDtmfOtpWithCore(VoiceSessionContext ctx, String otpCode) {
                return coreApproves.get() && "654321".equals(otpCode);
            }
        };

        VoiceSessionContext ctx = machine.startSession("ws-1", "eoxys", "TWILIO");
        // Enter 6 wrong digits (123456) -> MUST NOT verify
        for (char c : "12345".toCharArray()) {
            assertEquals(VoiceSessionStateMachine.DtmfVerificationOutcome.PENDING_MORE_DIGITS,
                    machine.appendDtmfDigit(ctx, String.valueOf(c)));
        }
        assertEquals(VoiceSessionStateMachine.DtmfVerificationOutcome.INVALID_OR_EXPIRED,
                machine.appendDtmfDigit(ctx, "6"));
        assertFalse(ctx.isCustomerVerified());

        // Now core approves "654321"
        coreApproves.set(true);
        for (char c : "65432".toCharArray()) {
            assertEquals(VoiceSessionStateMachine.DtmfVerificationOutcome.PENDING_MORE_DIGITS,
                    machine.appendDtmfDigit(ctx, String.valueOf(c)));
        }
        assertEquals(VoiceSessionStateMachine.DtmfVerificationOutcome.VERIFIED,
                machine.appendDtmfDigit(ctx, "1"));
        assertTrue(ctx.isCustomerVerified());
    }

    @Test
    void endAndMeterSessionByCallIdRejectsUnknownOrCrossTenantSessions() {
        AtomicLong meteredSeconds = new AtomicLong(-1);
        VoiceSessionStateMachine machine = new VoiceSessionStateMachine(
                new ObjectMapper(), "http://localhost:8081", "http://localhost:8082", "test-secret") {
            @Override
            public Map<String, Object> meterExactProRataCall(
                    String tenantKey, String callSessionId, long connectedSeconds, String channel) {
                meteredSeconds.set(connectedSeconds);
                return Map.of("metered", true, "connectedSeconds", connectedSeconds);
            }
        };

        VoiceSessionContext ctx = machine.startSession("ws-2", "eoxys", "BROWSER");

        // Unknown session ID rejected
        assertTrue(machine.endAndMeterSessionByCallId("eoxys", "forged_session_id").isEmpty());
        // Cross-tenant attempt rejected
        assertTrue(machine.endAndMeterSessionByCallId("other-tenant", ctx.getCallSessionId()).isEmpty());
        // Valid tenant + server-tracked session succeeds and meters server-computed seconds
        Optional<Map<String, Object>> result = machine.endAndMeterSessionByCallId("eoxys", ctx.getCallSessionId());
        assertTrue(result.isPresent());
        assertTrue(meteredSeconds.get() >= 0 && meteredSeconds.get() < 60);
        // Replay after session already ended is rejected
        assertTrue(machine.endAndMeterSessionByCallId("eoxys", ctx.getCallSessionId()).isEmpty());
    }
}
