package com.supportplatform.voice.modules.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Manages live Voice Session lifecycle, DTMF OTP verification bridge,
 * AI turn forwarding to core-platform-service, and exact pro-rata call-end
 * credit metering.
 */
@Slf4j
@Service
public class VoiceSessionStateMachine {

    private final ObjectMapper objectMapper;
    private final String coreBaseUrl;
    private final String aiBaseUrl;
    private final String gatewaySharedSecret;
    private final ObjectProvider<DiscoveryClient> discoveryClientProvider;
    private final java.util.concurrent.atomic.AtomicInteger rrCounter = new java.util.concurrent.atomic.AtomicInteger(
            0);
    private final Retry meteringRetry = Retry.of("voice-billing-metering", RetryConfig.custom()
            .maxAttempts(3)
            .waitDuration(Duration.ofMillis(300))
            .retryExceptions(IOException.class)
            .build());
    private volatile HttpClient httpClient;
    private final Map<String, VoiceSessionContext> activeSessions = new ConcurrentHashMap<>();

    @Autowired
    public VoiceSessionStateMachine(
            ObjectMapper objectMapper,
            @Value("${platform.interservice.core-base-url:http://localhost:8081}") String coreBaseUrl,
            @Value("${platform.interservice.ai-base-url:http://localhost:8082}") String aiBaseUrl,
            @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}") String gatewaySharedSecret,
            ObjectProvider<DiscoveryClient> discoveryClientProvider) {
        this.objectMapper = objectMapper;
        this.coreBaseUrl = coreBaseUrl.endsWith("/") ? coreBaseUrl.substring(0, coreBaseUrl.length() - 1) : coreBaseUrl;
        this.aiBaseUrl = aiBaseUrl.endsWith("/") ? aiBaseUrl.substring(0, aiBaseUrl.length() - 1) : aiBaseUrl;
        this.gatewaySharedSecret = gatewaySharedSecret;
        this.discoveryClientProvider = discoveryClientProvider;
    }

    public VoiceSessionStateMachine(
            ObjectMapper objectMapper, String coreBaseUrl, String aiBaseUrl, String gatewaySharedSecret) {
        this(objectMapper, coreBaseUrl, aiBaseUrl, gatewaySharedSecret, null);
    }

    protected String resolveServiceBaseUrl(String serviceId, String fallbackUrl) {
        DiscoveryClient dc = discoveryClientProvider != null ? discoveryClientProvider.getIfAvailable() : null;
        if (dc != null) {
            try {
                List<ServiceInstance> instances = dc.getInstances(serviceId);
                if (instances != null && !instances.isEmpty()) {
                    ServiceInstance chosen = instances
                            .get(Math.floorMod(rrCounter.getAndIncrement(), instances.size()));
                    return chosen.getUri().toString().replaceAll("/$", "");
                }
            } catch (Exception ex) {
                log.debug("Eureka lookup for {} fell back to configured URL: {}", serviceId, ex.getMessage());
            }
        }
        return fallbackUrl;
    }

    private String resolveCoreBaseUrl() {
        return resolveServiceBaseUrl("core-platform-service", coreBaseUrl);
    }

    private String resolveAiBaseUrl() {
        return resolveServiceBaseUrl("ai-rag-policy-service", aiBaseUrl);
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            this.httpClient = client;
        }
        return client;
    }

    public VoiceSessionContext startSession(String wsSessionId, String tenantKey, String provider) {
        VoiceSessionContext ctx = VoiceSessionContext.builder()
                .callSessionId("voice_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                .tenantKey(tenantKey)
                .provider(provider.toUpperCase())
                .state(VoiceSessionState.LISTENING)
                .connectedAt(Instant.now())
                .dtmfBuffer(new StringBuilder())
                .customerVerified(false)
                .metered(false)
                .build();
        activeSessions.put(wsSessionId, ctx);
        log.info("Started voice session: callSessionId={}, tenantKey={}, provider={}",
                ctx.getCallSessionId(), tenantKey, provider);
        return ctx;
    }

    public VoiceSessionContext getSession(String wsSessionId) {
        return activeSessions.get(wsSessionId);
    }

    public java.util.Optional<VoiceSessionContext> findByConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return java.util.Optional.empty();
        }
        return activeSessions.values().stream()
                .filter(c -> conversationId.equalsIgnoreCase(c.getConversationId()))
                .findFirst();
    }

    public void forwardCustomerSpeechOnlyDuringHumanTakeover(VoiceSessionContext ctx, String transcriptText) {
        if (ctx == null || transcriptText == null || transcriptText.isBlank()) {
            return;
        }
        JsonNode meta = objectMapper.valueToTree(Map.of(
                "detectedIntent", "HUMAN_TAKEOVER",
                "sentiment", "NEUTRAL",
                "recommendedResolutionType", "ESCALATED_HUMAN",
                "rollingSummary", "",
                "actionTriggered", false,
                "requiresHumanInvolvement", false
        ));
        queueTurnPersistence(ctx, transcriptText, "", meta);
    }

    public enum DtmfVerificationOutcome {
        PENDING_MORE_DIGITS,
        VERIFIED,
        INVALID_OR_EXPIRED
    }

    public DtmfVerificationOutcome appendDtmfDigit(VoiceSessionContext ctx, String digit) {
        if (ctx == null || digit == null || digit.isBlank()) {
            return DtmfVerificationOutcome.PENDING_MORE_DIGITS;
        }
        String digitsOnly = digit.replaceAll("[^0-9]", "");
        if (digitsOnly.isEmpty()) {
            return DtmfVerificationOutcome.PENDING_MORE_DIGITS;
        }
        ctx.getDtmfBuffer().append(digitsOnly);
        // 6-digit DTMF OTP verification bridge — strictly verified against
        // core-platform-service
        if (ctx.getDtmfBuffer().length() >= 6) {
            String otpCode = ctx.getDtmfBuffer().substring(0, 6);
            ctx.getDtmfBuffer().setLength(0);
            boolean verified = verifyDtmfOtpWithCore(ctx, otpCode);
            ctx.setState(VoiceSessionState.LISTENING);
            if (verified) {
                ctx.setCustomerVerified(true);
                log.info("DTMF 6-digit OTP cryptographically verified for callSessionId={}", ctx.getCallSessionId());
                return DtmfVerificationOutcome.VERIFIED;
            }
            ctx.setCustomerVerified(false);
            log.warn("DTMF 6-digit OTP rejected for callSessionId={}, tenant={}",
                    ctx.getCallSessionId(), ctx.getTenantKey());
            return DtmfVerificationOutcome.INVALID_OR_EXPIRED;
        }
        ctx.setState(VoiceSessionState.DTMF_AUTH_PENDING);
        return DtmfVerificationOutcome.PENDING_MORE_DIGITS;
    }

    protected boolean verifyDtmfOtpWithCore(VoiceSessionContext ctx, String otpCode) {
        String handle = (ctx.getSenderHandle() != null && !ctx.getSenderHandle().isBlank())
                ? ctx.getSenderHandle()
                : ctx.getCallSessionId();
        String channelType = "BROWSER".equalsIgnoreCase(ctx.getProvider()) ? "WEB_VOICE_CHAT" : "TELEPHONE_CALL";
        try {
            Map<String, Object> body = Map.of(
                    "channelType", channelType,
                    "senderHandle", handle,
                    "otpCode", otpCode);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveCoreBaseUrl() + "/api/v1/public/channels/" + ctx.getTenantKey()
                            + "/verify/confirm-otp"))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                return data.path("verified").asBoolean(false);
            }
        } catch (Exception ex) {
            log.warn("DTMF OTP verification call failed for callSessionId={}: {}",
                    ctx.getCallSessionId(), ex.getMessage());
        }
        return false;
    }

    /**
     * Ultra-low-latency Streaming Turn Orchestrator:
     * Calls ai-rag-policy-service's NDJSON streaming endpoint directly (zero
     * blocking DB hops),
     * invokes onSentence(sentence) the instant Sentence #1 finishes generating, and
     * persists the
     * Q&A transcript + summary + action ticket asynchronously to
     * core-platform-service.
     */
    public VoiceTurnOutcome streamTurnDirectlyFromAi(
            VoiceSessionContext ctx, String transcriptText, Consumer<String> onSentence) {
        if (transcriptText == null || transcriptText.isBlank()) {
            return new VoiceTurnOutcome("", ctx.getConversationId(), "AI_ACTIVE", null, "UNVERIFIED");
        }
        ctx.setState(VoiceSessionState.THINKING);
        String tenantSchema = "tenant_" + ctx.getTenantKey().trim().toLowerCase().replaceAll("[^a-z0-9_]", "");
        StringBuilder fullReply = new StringBuilder();
        JsonNode doneData = null;

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            if (ctx.getConversationId() != null && !ctx.getConversationId().isBlank()) {
                payload.put("conversationId", ctx.getConversationId());
            }
            payload.put("customerMessage", transcriptText);
            payload.put("customerName", ctx.getSenderName() != null ? ctx.getSenderName() : "Voice Caller");
            payload.put("channel", "WEB_VOICE_CHAT");
            payload.put("customerVerified", ctx.isCustomerVerified());
            payload.put("preferredLanguage", ctx.getPreferredLanguage() != null ? ctx.getPreferredLanguage() : "en");
            payload.put("history", ctx.getRecentHistory() != null ? ctx.getRecentHistory() : List.of());
            if (ctx.isInterruptedMidTurn() && ctx.getLastSpokenPrefix() != null && !ctx.getLastSpokenPrefix().isBlank()) {
                payload.put("interruptedAssistantPrefix", ctx.getLastSpokenPrefix());
            }
            ctx.setInterruptedMidTurn(false);
            ctx.setLastSpokenPrefix("");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveAiBaseUrl() + "/api/v1/ai/internal/orchestrate-stream"))
                    .timeout(Duration.ofSeconds(55))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                    .header("X-Tenant-Schema", tenantSchema)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<InputStream> response = getHttpClient().send(request,
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.isBlank())
                            continue;
                        JsonNode frame = objectMapper.readTree(line);
                        String type = frame.path("type").asText("");
                        if ("sentence".equals(type)) {
                            String sentence = frame.path("text").asText("").trim();
                            if (!sentence.isEmpty()) {
                                if (!fullReply.isEmpty())
                                    fullReply.append(' ');
                                fullReply.append(sentence);
                                ctx.setState(VoiceSessionState.SPEAKING);
                                onSentence.accept(sentence);
                            }
                        } else if ("done".equals(type)) {
                            doneData = frame.path("data");
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Direct streaming AI call failed ({}): falling back to core omnichannel.", ex.getMessage());
            VoiceTurnOutcome fallback = forwardTranscriptToCoreOmnichannel(ctx, transcriptText);
            if (!fallback.replyText().isBlank()) {
                onSentence.accept(fallback.replyText());
            }
            return fallback;
        }

        String finalText = !fullReply.isEmpty()
                ? fullReply.toString()
                : (doneData != null ? doneData.path("replyText").asText("")
                        : "I heard you clearly. How else may I help?");

        // Keep last 6 messages in session memory for fast multi-turn voice context
        if (ctx.getRecentHistory() != null) {
            ctx.getRecentHistory().add(Map.of("role", "user", "content", transcriptText));
            ctx.getRecentHistory().add(Map.of("role", "assistant", "content", finalText));
            while (ctx.getRecentHistory().size() > 6) {
                ctx.getRecentHistory().remove(0);
            }
        }

        // Persist conversation turn serially so Turn 1 creates conversationId cleanly before Turn 2 runs,
        // and await synchronously only when an action/escalation ticket number must be returned right away.
        final JsonNode finalDoneData = doneData;
        CompletableFuture<Void> persistFuture = queueTurnPersistence(ctx, transcriptText, finalText, finalDoneData);
        boolean needsImmediateTicket = finalDoneData != null
                && (finalDoneData.path("actionTriggered").asBoolean(false)
                || finalDoneData.path("requiresHumanInvolvement").asBoolean(false));
        if (needsImmediateTicket) {
            try {
                persistFuture.get(2500, TimeUnit.MILLISECONDS);
            } catch (Exception ex) {
                log.debug("Timed out awaiting immediate ticket persistence: {}", ex.getMessage());
            }
        }

        boolean shouldEndCall = doneData != null && doneData.path("shouldEndCall").asBoolean(false);
        return new VoiceTurnOutcome(finalText, ctx.getConversationId(), "AI_ACTIVE", ctx.getTicketNumber(),
                ctx.isCustomerVerified() ? "OTP_VERIFIED" : "UNVERIFIED", shouldEndCall);
    }

    /**
     * Persists the final caller goodbye utterance and AI closing reply asynchronously
     * so auto-hangup turns are never missing from the conversation transcript.
     */
    public void recordClosingTurnAsync(VoiceSessionContext ctx, String customerMessage, String aiReply) {
        if (ctx == null || customerMessage == null || customerMessage.isBlank()) {
            return;
        }
        if (ctx.getRecentHistory() != null) {
            ctx.getRecentHistory().add(Map.of("role", "user", "content", customerMessage));
            ctx.getRecentHistory().add(Map.of("role", "assistant", "content", aiReply));
        }
        JsonNode closingMeta = objectMapper.valueToTree(Map.of(
                "detectedIntent", "CALL_CLOSING",
                "sentiment", "POSITIVE",
                "recommendedResolutionType", "RESOLVED_BY_AI",
                "rollingSummary", "Caller concluded the conversation politely and ended the call.",
                "actionTriggered", false,
                "requiresHumanInvolvement", false
        ));
        queueTurnPersistence(ctx, customerMessage, aiReply, closingMeta);
    }

    private CompletableFuture<Void> queueTurnPersistence(
            VoiceSessionContext ctx, String customerMessage, String aiReply, JsonNode doneData) {
        return ctx.getPendingPersistRef().updateAndGet(prev ->
                prev.handle((ignored, err) -> null)
                        .thenRunAsync(() -> persistStreamedTurnAsync(ctx, customerMessage, aiReply, doneData)));
    }

    private void persistStreamedTurnAsync(
            VoiceSessionContext ctx, String customerMessage, String aiReply, JsonNode doneData) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            if (ctx.getConversationId() != null)
                body.put("conversationId", ctx.getConversationId());
            body.put("senderHandle", ctx.getSenderHandle() != null ? ctx.getSenderHandle() : ctx.getCallSessionId());
            body.put("senderName", ctx.getSenderName() != null ? ctx.getSenderName() : "Voice Caller");
            body.put("customerMessage", customerMessage);
            body.put("aiReply", aiReply);
            if (doneData != null) {
                body.put("detectedIntent", doneData.path("detectedIntent").asText("GENERAL_FAQ"));
                body.put("sentiment", doneData.path("sentiment").asText("NEUTRAL"));
                body.put("resolutionType", doneData.path("recommendedResolutionType").asText("RESOLVED_BY_AI"));
                body.put("rollingSummary", doneData.path("rollingSummary").asText(""));
                body.put("actionTriggered", doneData.path("actionTriggered").asBoolean(false));
                body.put("requiresHumanInvolvement", doneData.path("requiresHumanInvolvement").asBoolean(false));
            }
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveCoreBaseUrl() + "/api/v1/internal/channels/" + ctx.getTenantKey()
                            + "/web-voice/record-turn"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                String savedConvId = data.path("conversationId").asText("");
                if (!savedConvId.isBlank()) {
                    ctx.setConversationId(savedConvId);
                }
                String savedOwnership = data.path("ownershipState").asText("");
                if (!savedOwnership.isBlank()) {
                    ctx.setOwnershipState(savedOwnership);
                }
                if (ctx.isBrowserSession() && ctx.getOutboundFrameEmitter() != null && ctx.getConversationId() != null) {
                    try {
                        ctx.getOutboundFrameEmitter().accept(objectMapper.writeValueAsString(Map.of(
                                "event", "session_linked",
                                "conversationId", ctx.getConversationId(),
                                "ownershipState", ctx.getOwnershipState() != null ? ctx.getOwnershipState() : "AI_ACTIVE",
                                "ticketNumber", data.path("ticketNumber").asText(""))));
                    } catch (Exception ignored) {
                    }
                }
                String savedTicket = data.path("ticketNumber").asText("");
                if (!savedTicket.isBlank()) {
                    ctx.setTicketNumber(savedTicket);
                }
            }
        } catch (Exception ex) {
            log.warn("Async voice turn persistence failed: {}", ex.getMessage());
        }
    }

    public VoiceTurnOutcome forwardTranscriptToCoreOmnichannel(VoiceSessionContext ctx, String transcriptText) {
        if (transcriptText == null || transcriptText.isBlank()) {
            return new VoiceTurnOutcome("", ctx.getConversationId(), "AI_ACTIVE", null, "UNVERIFIED");
        }
        ctx.setState(VoiceSessionState.THINKING);
        try {
            boolean isBrowser = "BROWSER".equalsIgnoreCase(ctx.getProvider());
            String endpointSegment = isBrowser ? "web-voice/messages" : "telephone/webhook";
            String handle = (ctx.getSenderHandle() != null && !ctx.getSenderHandle().isBlank())
                    ? ctx.getSenderHandle()
                    : ctx.getCallSessionId();
            String name = (ctx.getSenderName() != null && !ctx.getSenderName().isBlank())
                    ? ctx.getSenderName()
                    : "Voice Caller";

            Map<String, Object> payload = new LinkedHashMap<>();
            if (ctx.getConversationId() != null && !ctx.getConversationId().isBlank()) {
                payload.put("conversationId", ctx.getConversationId());
            }
            payload.put("senderHandle", handle);
            payload.put("senderName", name);
            payload.put("message", transcriptText);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveCoreBaseUrl() + "/api/v1/public/channels/" + ctx.getTenantKey() + "/"
                            + endpointSegment))
                    .timeout(Duration.ofSeconds(55))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                String convId = data.path("conversationId").asText("");
                if (!convId.isBlank()) {
                    ctx.setConversationId(convId);
                }
                String replyText = data.path("replyText").asText(
                        "Thank you for calling E-Desk Support. How else may I assist you?");
                String state = data.path("conversationState").asText("AI_ACTIVE");
                String ticketNum = data.path("ticketNumber").isNull() ? null : data.path("ticketNumber").asText(null);
                String verification = data.path("verificationLevel").asText("UNVERIFIED");
                return new VoiceTurnOutcome(replyText, ctx.getConversationId(), state, ticketNum, verification);
            }
            log.warn("core-platform-service omnichannel returned HTTP {} for tenant={}",
                    response.statusCode(), ctx.getTenantKey());
        } catch (Exception ex) {
            log.warn("Failed to forward voice transcript to core-platform-service: {}", ex.getMessage());
        } finally {
            ctx.setState(VoiceSessionState.SPEAKING);
        }
        return new VoiceTurnOutcome(
                "I heard you clearly and logged your request. Could you please repeat or clarify that?",
                ctx.getConversationId(), "AI_ACTIVE", null, "UNVERIFIED");
    }

    public record VoiceTurnOutcome(
            String replyText,
            String conversationId,
            String conversationState,
            String ticketNumber,
            String verificationLevel,
            boolean shouldEndCall) {
        public VoiceTurnOutcome(
                String replyText,
                String conversationId,
                String conversationState,
                String ticketNumber,
                String verificationLevel) {
            this(replyText, conversationId, conversationState, ticketNumber, verificationLevel, false);
        }
    }

    public Map<String, Object> endAndMeterSession(String wsSessionId) {
        VoiceSessionContext ctx = activeSessions.remove(wsSessionId);
        if (ctx == null) {
            return Map.of("metered", false);
        }
        ctx.setEndedAt(Instant.now());
        ctx.setState(VoiceSessionState.ENDED);
        long seconds = ctx.connectedSeconds();
        try {
            ctx.getPendingPersistRef().get().get(2000, TimeUnit.MILLISECONDS);
        } catch (Exception ex) {
            log.debug("Timed out awaiting final turn persist before call finalization: {}", ex.getMessage());
        }

        String finalTicketNumber = finalizeVoiceCallTicket(ctx, seconds);
        Map<String, Object> metering = new LinkedHashMap<>(meterExactProRataCall(
                ctx.getTenantKey(),
                ctx.getCallSessionId(),
                seconds,
                "BROWSER".equalsIgnoreCase(ctx.getProvider()) ? "WEB_VOICE_CHAT" : "TELEPHONE_CALL"));
        if (ctx.getConversationId() != null && !ctx.getConversationId().isBlank()) {
            metering.put("conversationId", ctx.getConversationId());
        }
        if (finalTicketNumber != null && !finalTicketNumber.isBlank()) {
            metering.put("ticketNumber", finalTicketNumber);
        }
        if (ctx.getTrackingToken() != null && !ctx.getTrackingToken().isBlank()) {
            metering.put("trackingToken", ctx.getTrackingToken());
        }
        return metering;
    }

    private String finalizeVoiceCallTicket(VoiceSessionContext ctx, long seconds) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            if (ctx.getConversationId() != null && !ctx.getConversationId().isBlank()) {
                body.put("conversationId", ctx.getConversationId());
            }
            body.put("senderHandle", ctx.getSenderHandle() != null ? ctx.getSenderHandle() : ctx.getCallSessionId());
            body.put("senderName", ctx.getSenderName() != null ? ctx.getSenderName() : "Voice Caller");
            body.put("connectedSeconds", Math.max(0L, seconds));
            body.put("language", ctx.getPreferredLanguage() != null ? ctx.getPreferredLanguage() : "en");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveCoreBaseUrl() + "/api/v1/internal/channels/" + ctx.getTenantKey()
                            + "/web-voice/finalize-call"))
                    .timeout(Duration.ofSeconds(4))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                String convId = data.path("conversationId").asText("");
                if (!convId.isBlank()) {
                    ctx.setConversationId(convId);
                }
                String ticketNum = data.path("ticketNumber").asText("");
                String tktToken = data.path("trackingToken").asText("");
                if (!tktToken.isBlank()) {
                    ctx.setTrackingToken(tktToken);
                }
                if (!ticketNum.isBlank()) {
                    ctx.setTicketNumber(ticketNum);
                    return ticketNum;
                }
            } else {
                log.warn("Post-call finalize-call returned HTTP {} for tenant={}",
                        response.statusCode(), ctx.getTenantKey());
            }
        } catch (Exception ex) {
            log.warn("Post-call ticket creation call failed for session={}: {}",
                    ctx.getCallSessionId(), ex.getMessage());
        }
        return ctx.getTicketNumber();
    }

    /**
     * Server-authoritative call termination & metering by callSessionId.
     * Strictly computes connectedSeconds from server-tracked connectedAt and
     * verifies tenantKey ownership.
     */
    public java.util.Optional<Map<String, Object>> endAndMeterSessionByCallId(String tenantKey, String callSessionId) {
        if (tenantKey == null || tenantKey.isBlank() || callSessionId == null || callSessionId.isBlank()) {
            return java.util.Optional.empty();
        }
        for (Map.Entry<String, VoiceSessionContext> entry : activeSessions.entrySet()) {
            VoiceSessionContext ctx = entry.getValue();
            if (callSessionId.equals(ctx.getCallSessionId()) && tenantKey.equalsIgnoreCase(ctx.getTenantKey())) {
                return java.util.Optional.of(endAndMeterSession(entry.getKey()));
            }
        }
        return java.util.Optional.empty();
    }

    public java.util.Optional<String> resolveTenantKeyByPhoneNumber(String dialedNumber) {
        if (dialedNumber == null || dialedNumber.isBlank()) {
            return java.util.Optional.empty();
        }
        try {
            String encoded = java.net.URLEncoder.encode(dialedNumber.trim(), java.nio.charset.StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(
                            resolveCoreBaseUrl() + "/api/v1/public/internal/routing/resolve-phone?phone=" + encoded))
                    .timeout(Duration.ofSeconds(4))
                    .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                    .GET()
                    .build();

            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                String tenantKey = objectMapper.readTree(response.body()).path("data").path("tenantKey").asText("");
                if (!tenantKey.isBlank()) {
                    return java.util.Optional.of(tenantKey);
                }
            }
            log.warn("Phone routing lookup for {} returned HTTP {}", dialedNumber, response.statusCode());
        } catch (Exception ex) {
            log.warn("Failed to resolve tenant for phone {}: {}", dialedNumber, ex.getMessage());
        }
        return java.util.Optional.empty();
    }

    public Map<String, Object> meterExactProRataCall(
            String tenantKey, String callSessionId, long connectedSeconds, String channel) {
        try {
            Map<String, Object> body = Map.of(
                    "tenantKey", tenantKey,
                    "callSessionId", callSessionId,
                    "connectedSeconds", Math.max(0L, connectedSeconds),
                    "idempotencyKey", "voice_call:" + tenantKey + ":" + callSessionId,
                    "channel", channel != null ? channel : "WEB_VOICE_CHAT");
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveCoreBaseUrl() + "/api/v1/billing/internal/meter-voice-call"))
                    .timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = Retry.decorateCheckedSupplier(meteringRetry, () -> {
                HttpResponse<String> res = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() >= 500) {
                    throw new IOException("Core billing metering transient HTTP " + res.statusCode());
                }
                return res;
            }).get();
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                return Map.of(
                        "metered", true,
                        "callSessionId", callSessionId,
                        "connectedSeconds", connectedSeconds,
                        "creditsCharged", data.path("creditsCharged").asDouble(0.0),
                        "balanceAfter", data.path("balanceAfter").asDouble(0.0));
            }
            log.warn("Core billing metering returned HTTP {} for callSessionId={}", response.statusCode(),
                    callSessionId);
        } catch (Throwable ex) {
            log.warn("Failed to meter voice call {}: {} - {}",
                    callSessionId, ex.getClass().getSimpleName(), ex.getMessage());
        }
        return Map.of(
                "metered", false,
                "callSessionId", callSessionId,
                "connectedSeconds", connectedSeconds);
    }
}
