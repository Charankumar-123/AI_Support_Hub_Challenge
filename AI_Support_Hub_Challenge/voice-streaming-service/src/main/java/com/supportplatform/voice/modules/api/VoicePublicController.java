package com.supportplatform.voice.modules.api;

import com.supportplatform.voice.modules.security.TwilioSignatureVerifier;
import com.supportplatform.voice.modules.session.VoiceSessionStateMachine;
import com.supportplatform.voice.modules.speech.SpeechToTextStrategy;
import com.supportplatform.voice.modules.speech.SttProviderFactory;
import com.supportplatform.voice.modules.speech.TextToSpeechStrategy;
import com.supportplatform.voice.modules.speech.TtsProviderFactory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Public telephony webhooks (Twilio TwiML) and Browser Web Voice call-end metering endpoints.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/voice/public")
@RequiredArgsConstructor
public class VoicePublicController {

    private final VoiceSessionStateMachine stateMachine;
    private final SttProviderFactory sttProviderFactory;
    private final TtsProviderFactory ttsProviderFactory;
    private final TwilioSignatureVerifier twilioSignatureVerifier;

    @Value("${platform.voice.public-ws-base-url:wss://your-domain.example.com}")
    private String publicWsBaseUrl;

    @GetMapping("/capabilities")
    public ResponseEntity<Map<String, Object>> getCapabilities() {
        SpeechToTextStrategy enStt = sttProviderFactory.resolveForLanguage("en");
        SpeechToTextStrategy indicStt = sttProviderFactory.resolveForLanguage("hi-IN");
        TextToSpeechStrategy enTts = ttsProviderFactory.resolveForLanguage("en");
        TextToSpeechStrategy indicTts = ttsProviderFactory.resolveForLanguage("hi-IN");
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "success", true,
                "message", "Voice streaming capabilities loaded.",
                "httpStatus", 200,
                "data", Map.of(
                        "sttProvider", enStt != null ? enStt.providerName() : "NONE",
                        "sttConfigured", sttProviderFactory.hasAnyConfiguredProvider(),
                        "indicSttProvider", indicStt != null ? indicStt.providerName() : "NONE",
                        "ttsProvider", enTts != null ? enTts.providerName() : "NONE",
                        "ttsConfigured", ttsProviderFactory.hasAnyConfiguredProvider(),
                        "indicTtsProvider", indicTts != null ? indicTts.providerName() : "NONE",
                        "supportedTransports", List.of("TWILIO", "EXOTEL", "BROWSER"),
                        "billingRate", "1.00 credit per connected voice minute (exact pro-rata)"
                ),
                "timestampUtc", Instant.now().toString()
        ));
    }

    /**
     * Global Multi-Tenant Twilio Incoming Voice Webhook:
     * Reads the dialed destination number (`To`) from Twilio's form payload, resolves the owning
     * organization via core-platform-service (`public.tenant_phone_numbers`), and connects Twilio's
     * Media Stream directly to `/ws/voice/twilio/{resolvedTenantKey}`.
     */
    @PostMapping(value = "/twilio/incoming", produces = MediaType.APPLICATION_XML_VALUE)
    public Mono<ResponseEntity<String>> handleGlobalTwilioIncomingCall(
            @RequestParam(value = "To", required = false) String queryTo,
            @RequestHeader(value = "X-Twilio-Signature", required = false) String twilioSignature,
            ServerWebExchange exchange) {
        return exchange.getFormData().map(formData -> {
            String requestUri = exchange.getRequest().getURI().toString();
            String rawPath = exchange.getRequest().getURI().getRawPath();
            String rawQuery = exchange.getRequest().getURI().getRawQuery();
            String pathAndQuery = rawQuery != null ? rawPath + "?" + rawQuery : rawPath;
            String canonicalUrl = twilioSignatureVerifier.resolveCanonicalUrl(pathAndQuery, requestUri);
            if (!twilioSignatureVerifier.verify(canonicalUrl, formData, twilioSignature)) {
                log.warn("Rejected spoofed global Twilio webhook request (invalid X-Twilio-Signature).");
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("<Response><Reject /></Response>");
            }

            String dialedTo = formData.getFirst("To");
            if (dialedTo == null || dialedTo.isBlank()) {
                dialedTo = queryTo;
            }
            var tenantOpt = stateMachine.resolveTenantKeyByPhoneNumber(dialedTo);
            if (tenantOpt.isEmpty()) {
                String fallbackTwiml = """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <Response>
                            <Say voice="alice">Sorry, this support phone number is not currently assigned to an active organization. Goodbye.</Say>
                            <Hangup />
                        </Response>
                        """;
                return ResponseEntity.ok(fallbackTwiml);
            }
            return buildTwilioStreamResponse(tenantOpt.get());
        });
    }

    /**
     * Tenant-Scoped Twilio Incoming Voice Webhook (BYO-Twilio / Quick Dev Testing):
     * Instructs Twilio to open a bidirectional Media Stream WebSocket directly to voice-streaming-service.
     */
    @PostMapping(value = "/twilio/{tenantKey}/incoming", produces = MediaType.APPLICATION_XML_VALUE)
    public Mono<ResponseEntity<String>> handleTwilioIncomingCall(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Twilio-Signature", required = false) String twilioSignature,
            ServerWebExchange exchange) {
        return exchange.getFormData().map(formData -> {
            String requestUri = exchange.getRequest().getURI().toString();
            String rawPath = exchange.getRequest().getURI().getRawPath();
            String rawQuery = exchange.getRequest().getURI().getRawQuery();
            String pathAndQuery = rawQuery != null ? rawPath + "?" + rawQuery : rawPath;
            String canonicalUrl = twilioSignatureVerifier.resolveCanonicalUrl(pathAndQuery, requestUri);
            if (!twilioSignatureVerifier.verify(canonicalUrl, formData, twilioSignature)) {
                log.warn("Rejected spoofed tenant Twilio webhook request for tenant={} (invalid X-Twilio-Signature).", tenantKey);
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("<Response><Reject /></Response>");
            }
            return buildTwilioStreamResponse(tenantKey);
        });
    }

    private ResponseEntity<String> buildTwilioStreamResponse(String tenantKey) {
        String safeTenant = tenantKey.replaceAll("[^a-zA-Z0-9_-]", "");
        String wsBase = publicWsBaseUrl.endsWith("/")
                ? publicWsBaseUrl.substring(0, publicWsBaseUrl.length() - 1) : publicWsBaseUrl;
        String twiml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <Response>
                    <Say voice="alice">Welcome to E-Desk AI Voice Support. Connecting you now.</Say>
                    <Connect>
                        <Stream url="%s/ws/voice/twilio/%s" />
                    </Connect>
                </Response>
                """.formatted(wsBase, safeTenant);
        return ResponseEntity.ok(twiml);
    }

    /**
     * Global & Tenant Exotel PSTN Voicebot Webhook:
     * Returns dynamic Exotel WebSocket URL `/ws/voice/exotel/{tenantKey}` for Indian mobile PSTN calling.
     */
    @GetMapping("/exotel/incoming")
    @PostMapping("/exotel/incoming")
    public ResponseEntity<Map<String, Object>> handleGlobalExotelIncomingCall(
            @RequestParam(value = "To", required = false) String dialedTo,
            @RequestParam(value = "CallTo", required = false) String callTo) {
        String targetNumber = (dialedTo != null && !dialedTo.isBlank()) ? dialedTo : callTo;
        if (targetNumber == null || targetNumber.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Missing To/CallTo phone number parameter."));
        }
        var tenantOpt = stateMachine.resolveTenantKeyByPhoneNumber(targetNumber);
        if (tenantOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Phone number not assigned to any organization."));
        }
        return buildExotelWsResponse(tenantOpt.get());
    }

    @GetMapping("/exotel/{tenantKey}/incoming")
    @PostMapping("/exotel/{tenantKey}/incoming")
    public ResponseEntity<Map<String, Object>> handleTenantExotelIncomingCall(@PathVariable String tenantKey) {
        return buildExotelWsResponse(tenantKey);
    }

    private ResponseEntity<Map<String, Object>> buildExotelWsResponse(String tenantKey) {
        String safeTenant = tenantKey.replaceAll("[^a-zA-Z0-9_-]", "");
        String wsBase = publicWsBaseUrl.endsWith("/")
                ? publicWsBaseUrl.substring(0, publicWsBaseUrl.length() - 1) : publicWsBaseUrl;
        String wssUrl = wsBase + "/ws/voice/exotel/" + safeTenant;
        return ResponseEntity.ok(Map.of(
                "url", wssUrl,
                "ws_url", wssUrl,
                "tenantKey", safeTenant,
                "transport", "EXOTEL"));
    }

    @Data
    public static class EndWebVoiceCallRequestDto {
        @NotBlank(message = "callSessionId is required.")
        private String callSessionId;
    }

    /**
     * Browser Web Voice Call-End Metering Endpoint:
     * Strictly uses server-tracked session duration (ignores any client-supplied connectedSeconds)
     * to prevent denial-of-wallet attacks.
     */
    @PostMapping("/web/{tenantKey}/end-call")
    public ResponseEntity<Map<String, Object>> endWebVoiceCall(
            @PathVariable String tenantKey,
            @Valid @RequestBody EndWebVoiceCallRequestDto body) {
        String callSessionId = body.getCallSessionId().trim();
        var meteredOpt = stateMachine.endAndMeterSessionByCallId(tenantKey, callSessionId);
        if (meteredOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "status", "ERROR",
                    "success", false,
                    "message", "No active server-tracked voice session found for this tenant and callSessionId.",
                    "httpStatus", 404,
                    "timestampUtc", Instant.now().toString()
            ));
        }
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "success", true,
                "message", "Web voice call metered from server-tracked duration.",
                "httpStatus", 200,
                "data", meteredOpt.get(),
                "timestampUtc", Instant.now().toString()
        ));
    }
}
