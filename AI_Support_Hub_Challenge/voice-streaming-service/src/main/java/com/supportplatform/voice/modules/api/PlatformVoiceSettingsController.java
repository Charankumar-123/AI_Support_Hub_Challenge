package com.supportplatform.voice.modules.api;

import com.supportplatform.voice.modules.speech.SttProviderFactory;
import com.supportplatform.voice.modules.speech.TtsProviderFactory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Platform-Admin Zero-Trust Control Plane for the Global Voice Speech Engine (Option C).
 * API keys & local URLs remain strictly in server environment variables; Platform Super Admins
 * can inspect live health status and switch routing mode / Indic primary with zero restart.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/platform/voice")
@RequiredArgsConstructor
public class PlatformVoiceSettingsController {

    private static final Set<String> ALLOWED_MODES = Set.of("AUTO", "DEEPGRAM", "AI4BHARAT_LOCAL", "SARVAM", "BHASHINI");
    private static final Set<String> ALLOWED_INDIC = Set.of("AI4BHARAT_LOCAL", "SARVAM", "BHASHINI", "DEEPGRAM");

    private final SttProviderFactory sttProviderFactory;
    private final TtsProviderFactory ttsProviderFactory;

    @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}")
    private String gatewaySharedSecret;

    private volatile String updatedBy = "system-default";
    private volatile Instant updatedAt = Instant.now();

    @GetMapping("/speech-settings")
    public ResponseEntity<Map<String, Object>> getSpeechSettings(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String internalSecret,
            @RequestHeader(value = "X-User-Scope", required = false) String userScope) {
        verifyPlatformAdmin(internalSecret, userScope);
        return ResponseEntity.ok(envelope("Global voice speech settings loaded.", 200, buildSettingsPayload()));
    }

    @PutMapping("/speech-settings")
    public ResponseEntity<Map<String, Object>> updateSpeechSettings(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String internalSecret,
            @RequestHeader(value = "X-User-Scope", required = false) String userScope,
            @RequestHeader(value = "X-User-ID", required = false) String actorId,
            @Valid @RequestBody UpdateVoiceSpeechSettingsRequestDto req) {
        verifyPlatformAdmin(internalSecret, userScope);
        String nextMode = req.getRoutingMode().trim().toUpperCase();
        String nextIndic = (req.getIndicPrimary() != null && !req.getIndicPrimary().isBlank())
                ? req.getIndicPrimary().trim().toUpperCase()
                : sttProviderFactory.getIndicPrimary();

        if (!ALLOWED_MODES.contains(nextMode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported routingMode: " + nextMode);
        }
        if (!ALLOWED_INDIC.contains(nextIndic)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported indicPrimary: " + nextIndic);
        }

        sttProviderFactory.updateRouting(nextMode, nextIndic);
        ttsProviderFactory.updateRouting(nextMode, nextIndic);
        this.updatedBy = (actorId != null && !actorId.isBlank()) ? actorId : "platform-admin";
        this.updatedAt = Instant.now();
        log.info("Switched global voice speech routing to mode={}, indicPrimary={} by {}",
                nextMode, nextIndic, this.updatedBy);

        return ResponseEntity.ok(envelope("Global voice speech engine updated.", 200, buildSettingsPayload()));
    }

    private void verifyPlatformAdmin(String internalSecret, String authScope) {
        if (internalSecret == null || !MessageDigest.isEqual(
                gatewaySharedSecret.getBytes(StandardCharsets.UTF_8),
                internalSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing or invalid gateway trust header.");
        }
        if (!"PLATFORM".equalsIgnoreCase(authScope)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform Admin scope required.");
        }
    }

    private Map<String, Object> buildSettingsPayload() {
        String currentMode = sttProviderFactory.getMode();
        String currentIndic = sttProviderFactory.getIndicPrimary();
        List<Map<String, Object>> providers = List.of(
                providerStatus("DEEPGRAM", "Deepgram (Cloud)", "Live WebSocket STT + Aura-2 TTS (English)", currentMode, currentIndic),
                providerStatus("AI4BHARAT_LOCAL", "AI4Bharat (Local :8095)", "Self-hosted IndicConformer ASR + Neural TTS", currentMode, currentIndic),
                providerStatus("SARVAM", "Sarvam AI (Cloud)", "Saaras STT + Bulbul TTS (22 Indian languages + Hinglish)", currentMode, currentIndic),
                providerStatus("BHASHINI", "Bhashini / AI4Bharat (Cloud)", "Digital India ULCA ASR + TTS pipeline", currentMode, currentIndic)
        );
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("routingMode", currentMode);
        data.put("indicPrimary", currentIndic);
        data.put("updatedBy", updatedBy);
        data.put("updatedAtUtc", updatedAt.toString());
        data.put("availableProviders", providers);
        return data;
    }

    private Map<String, Object> providerStatus(
            String key, String displayName, String description, String currentMode, String currentIndic) {
        boolean sttReady = sttProviderFactory.isProviderReady(key);
        boolean ttsReady = ttsProviderFactory.isProviderReady(key);
        String activeRole = resolveActiveRole(key, currentMode, currentIndic);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("providerKey", key);
        m.put("displayName", displayName);
        m.put("description", description);
        m.put("sttReady", sttReady);
        m.put("ttsReady", ttsReady);
        m.put("configured", sttReady || ttsReady);
        m.put("active", activeRole != null);
        m.put("activeRole", activeRole);
        return m;
    }

    private String resolveActiveRole(String key, String currentMode, String currentIndic) {
        if ("AUTO".equalsIgnoreCase(currentMode)) {
            boolean isEn = "DEEPGRAM".equalsIgnoreCase(key);
            boolean isIndic = key.equalsIgnoreCase(currentIndic);
            if (isEn && isIndic) return "LIVE";
            if (isEn) return "LIVE · EN";
            if (isIndic) return "LIVE · INDIC";
            return null;
        }
        return key.equalsIgnoreCase(currentMode) ? "LIVE" : null;
    }

    private Map<String, Object> envelope(String message, int status, Object data) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("status", "SUCCESS");
        map.put("success", true);
        map.put("message", message);
        map.put("httpStatus", status);
        map.put("data", data);
        map.put("timestampUtc", Instant.now().toString());
        return map;
    }

    @Data
    public static class UpdateVoiceSpeechSettingsRequestDto {
        @NotBlank(message = "routingMode is required.")
        private String routingMode;
        private String indicPrimary;
    }
}
