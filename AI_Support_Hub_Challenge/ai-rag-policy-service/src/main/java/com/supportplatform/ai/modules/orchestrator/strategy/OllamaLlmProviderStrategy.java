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
 * Primary self-hosted LLM provider using local/private Ollama (/api/chat).
 */
@Slf4j
@Component
public class OllamaLlmProviderStrategy implements LlmProviderStrategy {

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String defaultModel;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public OllamaLlmProviderStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.llm.ollama.base-url:http://localhost:11434}") String baseUrl,
            @Value("${platform.llm.ollama.default-model:llama3.1}") String defaultModel,
            @Value("${platform.llm.ollama.timeout-ms:12000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        String cleanUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        // Avoid Windows IPv6 [::1] stalls when Ollama binds to 127.0.0.1
        this.baseUrl = cleanUrl.replace("://localhost:", "://127.0.0.1:");
        this.defaultModel = defaultModel;
        this.timeoutMs = timeoutMs;
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            client = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 3000)))
                    .build();
            this.httpClient = client;
        }
        return client;
    }

    @Override
    public String providerKey() {
        return "OLLAMA";
    }

    @Override
    public String displayName() {
        return "Ollama (Local Self-Hosted)";
    }

    @Override
    public String defaultModel() {
        return defaultModel;
    }

    @Override
    public boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank();
    }

    @Override
    public LlmGenerationResult generate(String modelName, List<LlmChatMessage> messages) {
        long start = System.currentTimeMillis();
        String effectiveModel = resolveOllamaModel(modelName);
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", effectiveModel);
            payload.put("stream", false);
            payload.put("keep_alive", "30m");
            payload.put("options", Map.of(
                    "num_predict", 85,
                    "temperature", 0.25
            ));
            payload.put("messages", messages.stream()
                    .map(m -> Map.of("role", m.getRole(), "content", m.getContent()))
                    .toList());

            String body = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/chat"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            long latency = System.currentTimeMillis() - start;

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                String content = root.path("message").path("content").asText("");
                if (!content.isBlank()) {
                    log.info("Ollama [{}] replied in {}ms", effectiveModel, latency);
                    return LlmGenerationResult.builder()
                            .providerUsed("OLLAMA")
                            .modelUsed(effectiveModel)
                            .content(content.trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build();
                }
            }
            log.warn("Ollama [{}] returned HTTP {} after {}ms", effectiveModel, response.statusCode(), latency);
        } catch (Exception ex) {
            log.warn("Ollama [{}] unreachable at {} after {}ms ({}): falling back gracefully.",
                    effectiveModel, baseUrl, System.currentTimeMillis() - start, ex.getMessage());
        }
        return LlmGenerationResult.builder()
                .providerUsed("OLLAMA")
                .modelUsed(effectiveModel)
                .content(null)
                .fallbackUsed(true)
                .latencyMs(System.currentTimeMillis() - start)
                .build();
    }

    @Override
    public LlmGenerationResult generateStream(
            String modelName, List<LlmChatMessage> messages, Consumer<String> onToken) {
        long start = System.currentTimeMillis();
        String effectiveModel = resolveOllamaModel(modelName);
        StringBuilder fullContent = new StringBuilder();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", effectiveModel);
            payload.put("stream", true);
            payload.put("keep_alive", "30m");
            payload.put("options", Map.of(
                    "num_predict", 85,
                    "temperature", 0.25
            ));
            payload.put("messages", messages.stream()
                    .map(m -> Map.of("role", m.getRole(), "content", m.getContent()))
                    .toList());

            String body = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/chat"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<InputStream> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.isBlank()) continue;
                        JsonNode node = objectMapper.readTree(line);
                        String token = node.path("message").path("content").asText("");
                        if (!token.isEmpty()) {
                            fullContent.append(token);
                            onToken.accept(token);
                        }
                        if (node.path("done").asBoolean(false)) {
                            break;
                        }
                    }
                }
                long latency = System.currentTimeMillis() - start;
                if (!fullContent.isEmpty()) {
                    log.info("Ollama stream [{}] completed in {}ms", effectiveModel, latency);
                    return LlmGenerationResult.builder()
                            .providerUsed("OLLAMA")
                            .modelUsed(effectiveModel)
                            .content(fullContent.toString().trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build();
                }
            }
            log.warn("Ollama stream [{}] returned HTTP {}", effectiveModel, response.statusCode());
        } catch (Exception ex) {
            log.warn("Ollama stream [{}] failed after {}ms at {}: {}",
                    effectiveModel, System.currentTimeMillis() - start, baseUrl, ex.getMessage());
        }
        return LlmGenerationResult.builder()
                .providerUsed("OLLAMA")
                .modelUsed(effectiveModel)
                .content(fullContent.isEmpty() ? null : fullContent.toString().trim())
                .fallbackUsed(fullContent.isEmpty())
                .latencyMs(System.currentTimeMillis() - start)
                .build();
    }

    private String resolveOllamaModel(String requested) {
        if (requested == null || requested.isBlank()) {
            return defaultModel;
        }
        String trimmed = requested.trim();
        String lower = trimmed.toLowerCase();
        // Guard against legacy cloud model placeholders (e.g. "gemini-2.5-pro / gpt-4o")
        if (trimmed.contains(" ") || trimmed.contains("/")
                || lower.startsWith("gpt-") || lower.startsWith("gemini-") || lower.startsWith("claude-")) {
            return defaultModel;
        }
        return trimmed;
    }
}
