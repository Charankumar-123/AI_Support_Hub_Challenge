package com.supportplatform.core.modules.omnichannel.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Internal HTTP client calling ai-rag-policy-service for live Ollama/OpenAI orchestration
 * and executive conversation summarization.
 */
@Slf4j
@Component
public class AiOrchestratorHttpClient {

    private final ObjectMapper objectMapper;
    private final String aiBaseUrl;
    private final String internalSecret;
    private final ObjectProvider<DiscoveryClient> discoveryClientProvider;
    private final AtomicInteger rrCounter = new AtomicInteger(0);
    private final CircuitBreaker aiCircuitBreaker;
    private final Retry aiRetry;
    private volatile HttpClient httpClient;

    @Autowired
    public AiOrchestratorHttpClient(
            ObjectMapper objectMapper,
            @Value("${platform.interservice.ai-http-base-url:http://localhost:8082}") String aiBaseUrl,
            @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}") String internalSecret,
            ObjectProvider<DiscoveryClient> discoveryClientProvider) {
        this.objectMapper = objectMapper;
        this.aiBaseUrl = aiBaseUrl.endsWith("/") ? aiBaseUrl.substring(0, aiBaseUrl.length() - 1) : aiBaseUrl;
        this.internalSecret = internalSecret;
        this.discoveryClientProvider = discoveryClientProvider;
        this.aiCircuitBreaker = CircuitBreaker.of("ai-orchestrator", CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50.0f)
                .waitDurationInOpenState(Duration.ofSeconds(20))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());
        this.aiRetry = Retry.of("ai-orchestrator", RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(250))
                .retryExceptions(IOException.class)
                .build());
    }

    public AiOrchestratorHttpClient(ObjectMapper objectMapper, String aiBaseUrl, String internalSecret) {
        this(objectMapper, aiBaseUrl, internalSecret, null);
    }

    protected String resolveAiBaseUrl() {
        DiscoveryClient dc = discoveryClientProvider != null ? discoveryClientProvider.getIfAvailable() : null;
        if (dc != null) {
            try {
                List<ServiceInstance> instances = dc.getInstances("ai-rag-policy-service");
                if (instances != null && !instances.isEmpty()) {
                    ServiceInstance chosen = instances.get(Math.floorMod(rrCounter.getAndIncrement(), instances.size()));
                    return chosen.getUri().toString().replaceAll("/$", "");
                }
            } catch (Exception ex) {
                log.debug("Eureka lookup for ai-rag-policy-service fell back to configured URL: {}", ex.getMessage());
            }
        }
        return aiBaseUrl;
    }

    public CircuitBreaker.State getCircuitBreakerState() {
        return aiCircuitBreaker.getState();
    }

    protected HttpResponse<String> sendWithResilience(HttpRequest request) throws Throwable {
        return Retry.decorateCheckedSupplier(aiRetry,
                CircuitBreaker.decorateCheckedSupplier(aiCircuitBreaker, () -> {
                    HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() >= 500) {
                        throw new IOException("Downstream ai-rag-policy-service returned HTTP " + response.statusCode());
                    }
                    return response;
                })).get();
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            this.httpClient = client;
        }
        return client;
    }

    public Optional<AiTurnResult> orchestrateTurn(
            String tenantSchema,
            UUID conversationId,
            String customerMessage,
            String customerName,
            String channel,
            boolean customerVerified,
            List<Map<String, String>> history) {
        return orchestrateTurn(tenantSchema, conversationId, customerMessage, customerName,
                channel, customerVerified, history, null, null);
    }

    public Optional<AiTurnResult> orchestrateTurn(
            String tenantSchema,
            UUID conversationId,
            String customerMessage,
            String customerName,
            String channel,
            boolean customerVerified,
            List<Map<String, String>> history,
            ToolCallResult preExecutedToolCall,
            String verifiedExternalContext) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("conversationId", conversationId);
            payload.put("customerMessage", customerMessage);
            payload.put("customerName", customerName);
            payload.put("channel", channel);
            payload.put("customerVerified", customerVerified);
            payload.put("history", history);
            if (preExecutedToolCall != null) {
                payload.put("preExecutedToolCall", preExecutedToolCall);
            }
            if (verifiedExternalContext != null && !verifiedExternalContext.isBlank()) {
                payload.put("verifiedExternalContext", verifiedExternalContext);
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveAiBaseUrl() + "/api/v1/ai/internal/orchestrate"))
                    .timeout(Duration.ofSeconds(50))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", internalSecret)
                    .header("X-Tenant-Schema", tenantSchema)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = sendWithResilience(request);
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                JsonNode toolNode = data.path("executedToolCall");
                ToolCallResult toolResult = null;
                if (toolNode != null && !toolNode.isMissingNode() && !toolNode.isNull()) {
                    toolResult = ToolCallResult.builder()
                            .toolName(toolNode.path("toolName").asText())
                            .riskLevel(toolNode.path("riskLevel").asText("LOW"))
                            .status(toolNode.path("status").asText("SUCCEEDED"))
                            .sanitizedInput(toolNode.path("sanitizedInput").asText("{}"))
                            .verifiedOutput(toolNode.path("verifiedOutput").asText("{}"))
                            .latencyMs(toolNode.path("latencyMs").asInt(0))
                            .build();
                }
                List<RagSourceItem> parsedSources = new java.util.ArrayList<>();
                JsonNode sourcesNode = data.path("sourcesUsed");
                if (sourcesNode != null && sourcesNode.isArray()) {
                    for (JsonNode sn : sourcesNode) {
                        parsedSources.add(RagSourceItem.builder()
                                .documentId(sn.path("documentId").asText(null))
                                .title(sn.path("title").asText(""))
                                .sourceType(sn.path("sourceType").asText("KNOWLEDGE_BASE"))
                                .versionNumber(sn.path("versionNumber").asInt(1))
                                .sectionHeading(sn.path("sectionHeading").asText(null))
                                .snippet(sn.path("snippet").asText(""))
                                .score(sn.path("score").asDouble(0.0))
                                .build());
                    }
                }
                Double confScore = data.hasNonNull("confidenceScore") ? data.path("confidenceScore").asDouble() : null;
                Boolean lowConf = data.hasNonNull("lowConfidence") ? data.path("lowConfidence").asBoolean() : null;
                Boolean clarif = data.hasNonNull("clarificationNeeded") ? data.path("clarificationNeeded").asBoolean() : null;
                return Optional.of(AiTurnResult.builder()
                        .replyText(data.path("replyText").asText())
                        .providerUsed(data.path("providerUsed").asText("OLLAMA"))
                        .modelUsed(data.path("modelUsed").asText("llama3.1"))
                        .detectedIntent(data.path("detectedIntent").asText("GENERAL_FAQ"))
                        .sentiment(data.path("sentiment").asText("NEUTRAL"))
                        .actionTriggered(data.path("actionTriggered").asBoolean(false))
                        .requiresHumanInvolvement(data.path("requiresHumanInvolvement").asBoolean(false))
                        .requiresSupervisorApproval(data.path("requiresSupervisorApproval").asBoolean(false))
                        .recommendedTicketPriority(data.path("recommendedTicketPriority").asText("MEDIUM"))
                        .recommendedResolutionType(data.path("recommendedResolutionType").asText("RESOLVED_BY_AI"))
                        .rollingSummary(data.path("rollingSummary").asText(""))
                        .sourcesUsed(parsedSources)
                        .confidenceScore(confScore)
                        .lowConfidence(lowConf)
                        .clarificationNeeded(clarif)
                        .executedToolCall(toolResult)
                        .build());
            }
            log.warn("ai-rag-policy-service orchestrate returned HTTP {}", response.statusCode());
        } catch (CallNotPermittedException cbEx) {
            log.warn("ai-rag-policy-service circuit breaker OPEN: fast-failing to safe deterministic orchestration.");
        } catch (Throwable ex) {
            log.warn("ai-rag-policy-service unreachable ({}): using safe deterministic orchestration.", ex.getMessage());
        }
        return Optional.empty();
    }

    public Optional<SummaryResult> summarizeConversation(
            String tenantSchema,
            UUID conversationId,
            String channel,
            List<Map<String, String>> transcript,
            List<String> toolCalls) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("conversationId", conversationId);
            payload.put("channel", channel);
            payload.put("transcript", transcript);
            payload.put("toolCalls", toolCalls);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveAiBaseUrl() + "/api/v1/ai/internal/summarize"))
                    .timeout(Duration.ofSeconds(50))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", internalSecret)
                    .header("X-Tenant-Schema", tenantSchema)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = sendWithResilience(request);
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                JsonNode followUpNode = data.path("requiresHumanFollowUp");
                Boolean requiresFollowUp = (followUpNode != null && !followUpNode.isMissingNode() && !followUpNode.isNull())
                        ? followUpNode.asBoolean()
                        : null;
                return Optional.of(SummaryResult.builder()
                        .summary(data.path("summary").asText())
                        .detectedIntent(data.path("detectedIntent").asText("GENERAL_INQUIRY"))
                        .sentiment(data.path("sentiment").asText("NEUTRAL"))
                        .requiresHumanFollowUp(requiresFollowUp)
                        .providerUsed(data.path("providerUsed").asText("OLLAMA"))
                        .build());
            }
        } catch (CallNotPermittedException cbEx) {
            log.warn("ai-rag-policy-service circuit breaker OPEN: skipping summarize.");
        } catch (Throwable ex) {
            log.warn("ai-rag-policy-service summarize unreachable: {}", ex.getMessage());
        }
        return Optional.empty();
    }

    @Data
    @Builder
    public static class RagSourceItem {
        private String documentId;
        private String title;
        private String sourceType;
        private Integer versionNumber;
        private String sectionHeading;
        private String snippet;
        private double score;
    }

    @Data
    @Builder
    public static class AiTurnResult {
        private String replyText;
        private String providerUsed;
        private String modelUsed;
        private String detectedIntent;
        private String sentiment;
        private boolean actionTriggered;
        private boolean requiresHumanInvolvement;
        private boolean requiresSupervisorApproval;
        private String recommendedTicketPriority;
        private String recommendedResolutionType;
        private String rollingSummary;
        private List<RagSourceItem> sourcesUsed;
        private Double confidenceScore;
        private Boolean lowConfidence;
        private Boolean clarificationNeeded;
        private ToolCallResult executedToolCall;
    }

    @Data
    @Builder
    public static class ToolCallResult {
        private String toolName;
        private String riskLevel;
        private String status;
        private String sanitizedInput;
        private String verifiedOutput;
        private int latencyMs;
    }

    @Data
    @Builder
    public static class SummaryResult {
        private String summary;
        private String detectedIntent;
        private String sentiment;
        private Boolean requiresHumanFollowUp;
        private String providerUsed;
    }
}
