package com.supportplatform.voice.modules.transport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.Map;

/**
 * Twilio Bidirectional Media Streams WebSocket adapter (G.711 mulaw 8kHz).
 */
@Component
@RequiredArgsConstructor
public class TwilioMediaStreamAdapter implements VoiceTransportAdapter {

    private final ObjectMapper objectMapper;

    @Override
    public String providerKey() {
        return "TWILIO";
    }

    @Override
    public String audioEncoding() {
        return "mulaw";
    }

    @Override
    public int sampleRate() {
        return 8000;
    }

    @Override
    public VoiceTransportEvent parseInboundFrame(String rawJson) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            String event = root.path("event").asText("");
            String streamSid = root.path("streamSid").asText("");
            return switch (event) {
                case "start" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.STARTED)
                        .streamSid(root.path("start").path("streamSid").asText(streamSid))
                        .callSid(root.path("start").path("callSid").asText(""))
                        .build();
                case "media" -> {
                    String payload = root.path("media").path("payload").asText("");
                    byte[] audio = payload.isBlank() ? new byte[0] : Base64.getDecoder().decode(payload);
                    yield VoiceTransportEvent.builder()
                            .type(VoiceTransportEvent.Type.AUDIO_CHUNK)
                            .streamSid(streamSid)
                            .audioPayload(audio)
                            .build();
                }
                case "dtmf" -> VoiceTransportEvent.builder()
                        .type(VoiceTransportEvent.Type.DTMF_DIGIT)
                        .streamSid(streamSid)
                        .dtmfDigit(root.path("dtmf").path("digit").asText(""))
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
                    "event", "media",
                    "streamSid", streamSid != null ? streamSid : "",
                    "media", Map.of("payload", Base64.getEncoder().encodeToString(audioBytes))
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
                    "streamSid", streamSid != null ? streamSid : ""
            ));
        } catch (Exception ex) {
            return "{}";
        }
    }
}
