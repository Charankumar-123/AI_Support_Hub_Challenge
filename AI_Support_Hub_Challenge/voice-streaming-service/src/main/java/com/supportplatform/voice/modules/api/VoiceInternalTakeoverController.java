package com.supportplatform.voice.modules.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.voice.modules.session.VoiceSessionContext;
import com.supportplatform.voice.modules.session.VoiceSessionStateMachine;
import com.supportplatform.voice.modules.speech.TtsProviderFactory;
import com.supportplatform.voice.modules.speech.normalizer.SpokenTextNormalizer;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Zero-Trust internal voice takeover bridge called by core-platform-service
 * to cancel pending AI turns on human takeover, announce state switches, and
 * stream live human agent replies as TTS audio into active customer calls.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/voice/internal/sessions")
@RequiredArgsConstructor
public class VoiceInternalTakeoverController {

    private final VoiceSessionStateMachine stateMachine;
    private final TtsProviderFactory ttsProviderFactory;
    private final SpokenTextNormalizer spokenTextNormalizer;
    private final ObjectMapper objectMapper;
    private final AtomicInteger outboundSeq = new AtomicInteger(500);

    @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}")
    private String gatewaySharedSecret = "edesk-internal-gateway-zero-trust-token-2026";

    @PostMapping("/{conversationId}/ownership")
    public ResponseEntity<Map<String, Object>> updateOwnership(
            @PathVariable String conversationId,
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String internalSecret,
            @RequestBody OwnershipUpdatePayload payload) {
        if (!isAuthorized(internalSecret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Forbidden"));
        }
        Optional<VoiceSessionContext> ctxOpt = stateMachine.findByConversationId(conversationId);
        if (ctxOpt.isEmpty()) {
            return ResponseEntity.ok(Map.of("activeVoiceSession", false));
        }

        VoiceSessionContext ctx = ctxOpt.get();
        // Increment turn generation immediately to cancel any in-flight AI LLM/TTS chunks.
        if (ctx.getTurnGenerationRef() != null) {
            ctx.getTurnGenerationRef().incrementAndGet();
        }
        if (payload.getOwnershipState() != null && !payload.getOwnershipState().isBlank()) {
            ctx.setOwnershipState(payload.getOwnershipState().trim().toUpperCase());
        }
        ctx.setActiveAgentName(payload.getAgentName());

        if (ctx.isBrowserSession() && ctx.getOutboundFrameEmitter() != null) {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("event", "ownership_changed");
            frame.put("conversationId", conversationId);
            frame.put("ownershipState", ctx.getOwnershipState());
            frame.put("activeAgentName", payload.getAgentName());
            frame.put("systemNoticeText", payload.getSystemNoticeText());
            emitJson(ctx, frame);
        }

        if (payload.getSystemNoticeText() != null && !payload.getSystemNoticeText().isBlank()) {
            CompletableFuture.runAsync(() -> speakToCaller(ctx, payload.getSystemNoticeText()));
        }

        return ResponseEntity.ok(Map.of(
                "activeVoiceSession", true,
                "ownershipState", ctx.getOwnershipState()));
    }

    @PostMapping("/{conversationId}/agent-message")
    public ResponseEntity<Map<String, Object>> deliverAgentMessage(
            @PathVariable String conversationId,
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String internalSecret,
            @RequestBody AgentMessagePayload payload) {
        if (!isAuthorized(internalSecret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Forbidden"));
        }
        Optional<VoiceSessionContext> ctxOpt = stateMachine.findByConversationId(conversationId);
        if (ctxOpt.isEmpty()) {
            return ResponseEntity.ok(Map.of("activeVoiceSession", false));
        }

        VoiceSessionContext ctx = ctxOpt.get();
        String agentName = payload.getAgentName() != null && !payload.getAgentName().isBlank()
                ? payload.getAgentName()
                : "Support Specialist";
        String content = payload.getContent() != null ? payload.getContent().trim() : "";
        boolean ttsReady = Boolean.TRUE.equals(payload.getSpeakAudio()) && ttsProviderFactory.hasAnyConfiguredProvider();

        if (ctx.isBrowserSession() && ctx.getOutboundFrameEmitter() != null && !content.isEmpty()) {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("event", "agent_message");
            frame.put("conversationId", conversationId);
            frame.put("senderName", agentName);
            frame.put("text", content);
            frame.put("hasAudio", ttsReady);
            emitJson(ctx, frame);
        }

        if (!content.isEmpty() && ttsReady) {
            CompletableFuture.runAsync(() -> speakToCaller(ctx, content));
        }

        return ResponseEntity.ok(Map.of(
                "activeVoiceSession", true,
                "ttsDispatched", ttsReady));
    }

    private void speakToCaller(VoiceSessionContext ctx, String text) {
        if (ctx.getOutboundFrameEmitter() == null || !ttsProviderFactory.hasAnyConfiguredProvider()) {
            return;
        }
        try {
            String lang = ctx.getPreferredLanguage() != null ? ctx.getPreferredLanguage() : "en";
            String spoken = spokenTextNormalizer.normalizeForSpeech(text, lang);
            if (spoken.isBlank()) {
                return;
            }
            byte[] audio = ttsProviderFactory.synthesizeWithFailover(
                    spoken,
                    ctx.getTransportAudioEncoding(),
                    ctx.getTransportSampleRate(),
                    lang);
            if (audio.length == 0) {
                return;
            }
            if (ctx.isBrowserSession()) {
                int idx = outboundSeq.incrementAndGet();
                Map<String, Object> chunkFrame = new LinkedHashMap<>();
                chunkFrame.put("event", "audio_chunk");
                chunkFrame.put("index", idx);
                chunkFrame.put("isFinalChunk", true);
                chunkFrame.put("isAgentAudio", true);
                chunkFrame.put("encoding", ctx.getTransportAudioEncoding());
                chunkFrame.put("payload", Base64.getEncoder().encodeToString(audio));
                emitJson(ctx, chunkFrame);
            } else if (ctx.getOutboundAudioEncoder() != null) {
                ctx.getOutboundFrameEmitter().accept(ctx.getOutboundAudioEncoder().apply(audio));
            }
        } catch (Exception ex) {
            log.warn("Failed speaking live agent audio on callSessionId={}: {}",
                    ctx.getCallSessionId(), ex.getMessage());
        }
    }

    private void emitJson(VoiceSessionContext ctx, Map<String, Object> payload) {
        try {
            ctx.getOutboundFrameEmitter().accept(objectMapper.writeValueAsString(payload));
        } catch (Exception ex) {
            log.debug("Failed emitting WS frame for conversationId={}: {}",
                    ctx.getConversationId(), ex.getMessage());
        }
    }

    private boolean isAuthorized(String secret) {
        if (secret == null || secret.isBlank() || gatewaySharedSecret == null || gatewaySharedSecret.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8),
                gatewaySharedSecret.getBytes(StandardCharsets.UTF_8));
    }

    @Data
    public static class OwnershipUpdatePayload {
        private String ownershipState;
        private String agentName;
        private String systemNoticeText;
    }

    @Data
    public static class AgentMessagePayload {
        private String agentName;
        private String content;
        private Boolean speakAudio = Boolean.TRUE;
    }
}
