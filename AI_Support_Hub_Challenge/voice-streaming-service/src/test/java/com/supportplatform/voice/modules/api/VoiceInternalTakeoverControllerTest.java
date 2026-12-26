package com.supportplatform.voice.modules.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.voice.modules.session.VoiceSessionContext;
import com.supportplatform.voice.modules.session.VoiceSessionState;
import com.supportplatform.voice.modules.session.VoiceSessionStateMachine;
import com.supportplatform.voice.modules.speech.TtsProviderFactory;
import com.supportplatform.voice.modules.speech.normalizer.SpokenTextNormalizer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VoiceInternalTakeoverControllerTest {

    @Test
    void rejectsUnauthorizedInternalSecret() {
        VoiceSessionStateMachine stateMachine = mock(VoiceSessionStateMachine.class);
        TtsProviderFactory ttsFactory = mock(TtsProviderFactory.class);
        SpokenTextNormalizer normalizer = new SpokenTextNormalizer(List.of());
        VoiceInternalTakeoverController controller = new VoiceInternalTakeoverController(
                stateMachine, ttsFactory, normalizer, new ObjectMapper());

        var payload = new VoiceInternalTakeoverController.OwnershipUpdatePayload();
        payload.setOwnershipState("HUMAN_ACTIVE");

        var resp = controller.updateOwnership("conv-1", "wrong-secret", payload);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void humanTakeoverCancelsInFlightAiGenerationAndSpeaksAgentMessage() throws Exception {
        VoiceSessionStateMachine stateMachine = mock(VoiceSessionStateMachine.class);
        TtsProviderFactory ttsFactory = mock(TtsProviderFactory.class);
        SpokenTextNormalizer normalizer = new SpokenTextNormalizer(List.of());

        AtomicLong turnGen = new AtomicLong(4L);
        List<String> emittedFrames = new CopyOnWriteArrayList<>();
        VoiceSessionContext ctx = VoiceSessionContext.builder()
                .callSessionId("voice_abc")
                .tenantKey("charanbrand")
                .provider("BROWSER")
                .conversationId("conv-live-1")
                .preferredLanguage("te-IN")
                .state(VoiceSessionState.LISTENING)
                .connectedAt(Instant.now())
                .browserSession(true)
                .transportAudioEncoding("linear16")
                .transportSampleRate(16000)
                .turnGenerationRef(turnGen)
                .outboundFrameEmitter(emittedFrames::add)
                .build();

        when(stateMachine.findByConversationId("conv-live-1")).thenReturn(Optional.of(ctx));
        when(ttsFactory.hasAnyConfiguredProvider()).thenReturn(true);
        when(ttsFactory.synthesizeWithFailover(anyString(), eq("linear16"), eq(16000), eq("te-IN")))
                .thenReturn(new byte[]{1, 2, 3, 4});

        VoiceInternalTakeoverController controller = new VoiceInternalTakeoverController(
                stateMachine, ttsFactory, normalizer, new ObjectMapper());
        // Inject default shared secret matching @Value default via reflection for unit test
        var field = VoiceInternalTakeoverController.class.getDeclaredField("gatewaySharedSecret");
        field.setAccessible(true);
        field.set(controller, "edesk-internal-gateway-zero-trust-token-2026");

        var ownPayload = new VoiceInternalTakeoverController.OwnershipUpdatePayload();
        ownPayload.setOwnershipState("HUMAN_ACTIVE");
        ownPayload.setAgentName("Priya Supervisor");
        ownPayload.setSystemNoticeText("Priya Supervisor joined.");

        var ownResp = controller.updateOwnership(
                "conv-live-1", "edesk-internal-gateway-zero-trust-token-2026", ownPayload);
        assertThat(ownResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(turnGen.get()).isGreaterThan(4L);
        assertThat(ctx.getOwnershipState()).isEqualTo("HUMAN_ACTIVE");
        assertThat(ctx.getActiveAgentName()).isEqualTo("Priya Supervisor");

        var msgPayload = new VoiceInternalTakeoverController.AgentMessagePayload();
        msgPayload.setAgentName("Priya Supervisor");
        msgPayload.setContent("నేను మీ సమస్యను పరిశీలిస్తున్నాను.");
        msgPayload.setSpeakAudio(true);

        var msgResp = controller.deliverAgentMessage(
                "conv-live-1", "edesk-internal-gateway-zero-trust-token-2026", msgPayload);
        assertThat(msgResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(ttsFactory, timeout(1500).atLeast(1))
                .synthesizeWithFailover(anyString(), eq("linear16"), anyInt(), eq("te-IN"));
        assertThat(emittedFrames).anyMatch(f -> f.contains("\"event\":\"ownership_changed\""));
        assertThat(emittedFrames).anyMatch(f -> f.contains("\"event\":\"agent_message\""));
    }
}
