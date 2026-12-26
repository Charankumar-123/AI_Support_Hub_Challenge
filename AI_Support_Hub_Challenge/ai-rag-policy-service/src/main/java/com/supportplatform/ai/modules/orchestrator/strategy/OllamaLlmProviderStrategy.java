package com.supportplatform.ai.modules.orchestrator.strategy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final boolean enabled;
    private volatile HttpClient httpClient;
    private volatile String cachedInstalledFallbackModel;
    private volatile long lastTagsCheckMs;

    public OllamaLlmProviderStrategy(
            ObjectMapper objectMapper,
            String baseUrl,
            String defaultModel,
            long timeoutMs) {
        this(objectMapper, baseUrl, defaultModel, timeoutMs, true);
    }

    @Autowired
    public OllamaLlmProviderStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.llm.ollama.base-url:http://localhost:11434}") String baseUrl,
            @Value("${platform.llm.ollama.default-model:llama3.1}") String defaultModel,
            @Value("${platform.llm.ollama.timeout-ms:12000}") long timeoutMs,
            @Value("${platform.llm.ollama.enabled:true}") boolean enabled) {
        this.objectMapper = objectMapper;
        String cleanUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        // Avoid Windows IPv6 [::1] stalls when Ollama binds to 127.0.0.1
        this.baseUrl = cleanUrl.replace("://localhost:", "://127.0.0.1:");
        this.defaultModel = defaultModel;
        this.timeoutMs = timeoutMs;
        this.enabled = enabled;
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
        return enabled && baseUrl != null && !baseUrl.isBlank();
    }

    @Override
    public LlmGenerationResult generate(String modelName, List<LlmChatMessage> messages) {
        String effectiveModel = resolveOllamaModel(modelName);
        OllamaAttempt attempt = executeGenerate(effectiveModel, messages);
        if (attempt.modelNotFound()) {
            String installed = resolveInstalledModelFallback(effectiveModel);
            if (installed != null && !installed.equalsIgnoreCase(effectiveModel)) {
                log.info("Retrying Ollama chat with installed model [{}] instead of missing [{}]", installed, effectiveModel);
                return executeGenerate(installed, messages).result();
            }
        }
        return attempt.result();
    }

    private record OllamaAttempt(LlmGenerationResult result, boolean modelNotFound) {}

    private OllamaAttempt executeGenerate(String effectiveModel, List<LlmChatMessage> messages) {
        long start = System.currentTimeMillis();
        boolean notFound = false;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", effectiveModel);
            payload.put("stream", false);
            payload.put("keep_alive", "30m");
            payload.put("options", Map.of(
                    "num_predict", 72,
                    "num_ctx", 2048,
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
                    return new OllamaAttempt(LlmGenerationResult.builder()
                            .providerUsed("OLLAMA")
                            .modelUsed(effectiveModel)
                            .content(content.trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build(), false);
                }
            }
            notFound = response.statusCode() == 404;
            log.warn("Ollama [{}] returned HTTP {} after {}ms", effectiveModel, response.statusCode(), latency);
        } catch (Exception ex) {
            log.warn("Ollama [{}] unreachable at {} after {}ms ({}): falling back gracefully.",
                    effectiveModel, baseUrl, System.currentTimeMillis() - start, ex.getMessage());
        }
        return new OllamaAttempt(LlmGenerationResult.builder()
                .providerUsed("OLLAMA")
                .modelUsed(effectiveModel)
                .content(null)
                .fallbackUsed(true)
                .latencyMs(System.currentTimeMillis() - start)
                .build(), notFound);
    }

    @Override
    public LlmGenerationResult generateStream(
            String modelName, List<LlmChatMessage> messages, Consumer<String> onToken) {
        String effectiveModel = resolveOllamaModel(modelName);
        OllamaAttempt attempt = executeGenerateStream(effectiveModel, messages, onToken);
        if (attempt.modelNotFound()) {
            String installed = resolveInstalledModelFallback(effectiveModel);
            if (installed != null && !installed.equalsIgnoreCase(effectiveModel)) {
                log.info("Retrying Ollama stream with installed model [{}] instead of missing [{}]", installed, effectiveModel);
                return executeGenerateStream(installed, messages, onToken).result();
            }
        }
        return attempt.result();
    }

    private OllamaAttempt executeGenerateStream(
            String effectiveModel, List<LlmChatMessage> messages, Consumer<String> onToken) {
        long start = System.currentTimeMillis();
        StringBuilder fullContent = new StringBuilder();
        boolean notFound = false;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", effectiveModel);
            payload.put("stream", true);
            payload.put("keep_alive", "30m");
            payload.put("options", Map.of(
                    "num_predict", 72,
                    "num_ctx", 2048,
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
                    return new OllamaAttempt(LlmGenerationResult.builder()
                            .providerUsed("OLLAMA")
                            .modelUsed(effectiveModel)
                            .content(fullContent.toString().trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build(), false);
                }
            }
            notFound = response.statusCode() == 404;
            log.warn("Ollama stream [{}] returned HTTP {}", effectiveModel, response.statusCode());
        } catch (Exception ex) {
            log.warn("Ollama stream [{}] failed after {}ms at {}: {}",
                    effectiveModel, System.currentTimeMillis() - start, baseUrl, ex.getMessage());
        }
        return new OllamaAttempt(LlmGenerationResult.builder()
                .providerUsed("OLLAMA")
                .modelUsed(effectiveModel)
                .content(fullContent.isEmpty() ? null : fullContent.toString().trim())
                .fallbackUsed(fullContent.isEmpty())
                .latencyMs(System.currentTimeMillis() - start)
                .build(), notFound);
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

    private String resolveInstalledModelFallback(String failedModel) {
        long now = System.currentTimeMillis();
        if (now - lastTagsCheckMs < 60_000L && cachedInstalledFallbackModel != null) {
            return cachedInstalledFallbackModel.equalsIgnoreCase(failedModel) ? null : cachedInstalledFallbackModel;
        }
        lastTagsCheckMs = now;
        try {
            HttpRequest tagsReq = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/tags"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> res = getHttpClient().send(tagsReq, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 200 && res.statusCode() < 300) {
                JsonNode models = objectMapper.readTree(res.body()).path("models");
                String preferred = null;
                String anyModel = null;
                if (models.isArray()) {
                    for (JsonNode m : models) {
                        String name = m.path("name").asText("").trim();
                        if (name.isEmpty() || name.equalsIgnoreCase(failedModel)) continue;
                        if (anyModel == null) anyModel = name;
                        String lower = name.toLowerCase();
                        if (preferred == null && !lower.contains("embed") && !lower.contains("coder")) {
                            preferred = name;
                        }
                    }
                }
                String chosen = preferred != null ? preferred : anyModel;
                if (chosen != null) {
                    cachedInstalledFallbackModel = chosen;
                    return chosen;
                }
            }
        } catch (Exception ex) {
            log.debug("Could not query Ollama /api/tags at {}: {}", baseUrl, ex.getMessage());
        }
        return null;
    }
}
