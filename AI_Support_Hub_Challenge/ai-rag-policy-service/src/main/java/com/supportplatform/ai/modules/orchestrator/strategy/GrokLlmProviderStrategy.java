package com.supportplatform.ai.modules.orchestrator.strategy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * xAI Grok LLM Strategy using xAI's OpenAI-compatible Chat Completions API with SSE streaming.
 * Configured strictly via GROK_API_KEY environment variable.
 */
@Slf4j
@Component
public class GrokLlmProviderStrategy implements LlmProviderStrategy {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String defaultModel;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public GrokLlmProviderStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.llm.grok.base-url:https://api.x.ai}") String baseUrl,
            @Value("${platform.llm.grok.api-key:}") String apiKey,
            @Value("${platform.llm.grok.default-model:grok-3-mini}") String defaultModel,
            @Value("${platform.llm.grok.timeout-ms:15000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.defaultModel = defaultModel;
        this.timeoutMs = timeoutMs;
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 4000)))
                    .build();
            this.httpClient = client;
        }
        return client;
    }

    @Override
    public String providerKey() {
        return "GROK";
    }

    @Override
    public String displayName() {
        return "xAI Grok";
    }

    @Override
    public String defaultModel() {
        return defaultModel;
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public LlmGenerationResult generate(String modelName, List<LlmChatMessage> messages) {
        long start = System.currentTimeMillis();
        String effectiveModel = (modelName != null && !modelName.isBlank()) ? modelName.trim() : defaultModel;
        if (!isConfigured()) {
            return fallback(effectiveModel, 0);
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", effectiveModel);
            payload.put("temperature", 0.2);
            payload.put("messages", messages.stream()
                    .map(m -> Map.of("role", m.getRole(), "content", m.getContent()))
                    .toList());

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/v1/chat/completions"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            long latency = System.currentTimeMillis() - start;
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                String content = root.path("choices").path(0).path("message").path("content").asText("");
                if (!content.isBlank()) {
                    return LlmGenerationResult.builder()
                            .providerUsed("GROK")
                            .modelUsed(effectiveModel)
                            .content(content.trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build();
                }
            } else {
                log.warn("Grok returned HTTP {} for model={}", response.statusCode(), effectiveModel);
            }
        } catch (Exception ex) {
            log.warn("Grok generation failed for model={}: {}", effectiveModel, ex.getMessage());
        }
        return fallback(effectiveModel, System.currentTimeMillis() - start);
    }

    @Override
    public LlmGenerationResult generateStream(
            String modelName, List<LlmChatMessage> messages, Consumer<String> onToken) {
        long start = System.currentTimeMillis();
        String effectiveModel = (modelName != null && !modelName.isBlank()) ? modelName.trim() : defaultModel;
        if (!isConfigured()) {
            return fallback(effectiveModel, 0);
        }
        StringBuilder fullContent = new StringBuilder();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", effectiveModel);
            payload.put("temperature", 0.2);
            payload.put("stream", true);
            payload.put("messages", messages.stream()
                    .map(m -> Map.of("role", m.getRole(), "content", m.getContent()))
                    .toList());

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/v1/chat/completions"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<InputStream> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (!line.startsWith("data:")) continue;
                        String data = line.substring(5).trim();
                        if (data.isEmpty() || "[DONE]".equals(data)) break;
                        JsonNode node = objectMapper.readTree(data);
                        String token = node.path("choices").path(0).path("delta").path("content").asText("");
                        if (!token.isEmpty()) {
                            fullContent.append(token);
                            onToken.accept(token);
                        }
                    }
                }
                long latency = System.currentTimeMillis() - start;
                if (!fullContent.isEmpty()) {
                    log.info("Grok stream [{}] completed in {}ms", effectiveModel, latency);
                    return LlmGenerationResult.builder()
                            .providerUsed("GROK")
                            .modelUsed(effectiveModel)
                            .content(fullContent.toString().trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build();
                }
            } else {
                log.warn("Grok stream returned HTTP {} for model={}", response.statusCode(), effectiveModel);
            }
        } catch (Exception ex) {
            log.warn("Grok stream failed for model={}: {}", effectiveModel, ex.getMessage());
        }
        return fallback(effectiveModel, System.currentTimeMillis() - start);
    }

    private LlmGenerationResult fallback(String model, long latency) {
        return LlmGenerationResult.builder()
                .providerUsed("GROK")
                .modelUsed(model)
                .content(null)
                .fallbackUsed(true)
                .latencyMs(latency)
                .build();
    }
}
