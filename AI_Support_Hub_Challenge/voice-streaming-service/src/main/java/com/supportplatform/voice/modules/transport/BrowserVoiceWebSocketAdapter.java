package com.supportplatform.voice.modules.transport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.Map;

/**
 * Browser Web Voice WebSocket adapter (for /support/:tenantKey live voice sessions).
 */
@Component
@RequiredArgsConstructor
public class BrowserVoiceWebSocketAdapter implements VoiceTransportAdapter {

    private final ObjectMapper objectMapper;

    @Override
    public String providerKey() {
        return "BROWSER";
    }

    @Override
    public String audioEncoding() {
        return "mp3";
    }

    @Override
    public int sampleRate() {
        return 16000;
    }

    @Override
    public VoiceTransportEvent parseInboundFrame(String rawJson) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            String event = root.path("event").asText("");
            String streamSid = root.path("sessionId").asText("");
            return switch (event) {
                case "start" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.STARTED)
                        .streamSid(streamSid)
                        .callSid(streamSid)
                        .senderHandle(root.path("senderHandle").asText(""))
                        .senderName(root.path("senderName").asText(""))
                        .greetingText(root.path("greetingText").asText(""))
                        .languageCode(root.path("language").asText("en"))
                        .build();
                case "set_language" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.SET_LANGUAGE)
                        .streamSid(streamSid)
                        .languageCode(root.path("language").asText("en"))
                        .build();
                case "audio" -> {
                    String payload = root.path("payload").asText("");
                    String contentType = root.path("contentType").asText("audio/webm");
                    byte[] audio = payload.isBlank() ? new byte[0] : Base64.getDecoder().decode(payload);
                    yield VoiceTransportEvent.builder()
                            .type(VoiceTransportEvent.Type.AUDIO_CHUNK)
                            .streamSid(streamSid)
                            .audioPayload(audio)
                            .contentType(contentType)
                            .build();
                }
                case "pcm_chunk" -> {
                    String payload = root.path("payload").asText("");
                    byte[] pcm = payload.isBlank() ? new byte[0] : Base64.getDecoder().decode(payload);
                    yield VoiceTransportEvent.builder()
                            .type(VoiceTransportEvent.Type.PCM_CHUNK)
                            .streamSid(streamSid)
                            .audioPayload(pcm)
                            .contentType("audio/l16")
                            .build();
                }
                case "barge_in" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.BARGE_IN)
                        .streamSid(streamSid)
                        .build();
                case "transcript" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.USER_TRANSCRIPT)
                        .streamSid(streamSid)
                        .transcriptText(root.path("text").asText(""))
                        .build();
                case "dtmf" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.DTMF_DIGIT)
                        .streamSid(streamSid)
                        .dtmfDigit(root.path("digit").asText(""))
                        .build();
                case "stop" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.STOPPED)
                        .streamSid(streamSid)
                        .build();
                default -> VoiceTransportEvent.builder().type(VoiceTransportEvent.Type.UNKNOWN).build();
            };
        } catch (Exception ex) {
            return VoiceTransportEvent.builder().type(VoiceTransportEvent.Type.UNKNOWN).build();
        }
    }

    @Override
    public String encodeOutboundAudio(String streamSid, byte[] audioBytes) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "event", "audio",
                    "sessionId", streamSid != null ? streamSid : "",
                    "encoding", "mp3",
                    "payload", Base64.getEncoder().encodeToString(audioBytes)
            ));
        } catch (Exception ex) {
            return "{}";
        }
    }

    @Override
    public String encodeBargeInClear(String streamSid) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "event", "clear",
                    "sessionId", streamSid != null ? streamSid : ""
            ));
        } catch (Exception ex) {
            return "{}";
        }
    }
}
