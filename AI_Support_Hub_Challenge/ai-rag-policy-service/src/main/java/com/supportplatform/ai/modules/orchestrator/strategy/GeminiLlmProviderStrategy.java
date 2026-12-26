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
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Native Google Gemini LLM Strategy supporting both synchronous generation
 * and real-time SSE token streaming (streamGenerateContent?alt=sse).
 * Configured strictly via GEMINI_API_KEY environment variable.
 */
@Slf4j
@Component
public class GeminiLlmProviderStrategy implements LlmProviderStrategy {

    private static final List<String> FALLBACK_MODELS = List.of(
            "gemini-3.5-flash-lite",
            "gemini-3.6-flash",
            "gemini-3.8-flash"
    );

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String defaultModel;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public GeminiLlmProviderStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.llm.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl,
            @Value("${platform.llm.gemini.api-key:}") String apiKey,
            @Value("${platform.llm.gemini.default-model:gemini-3.5-flash-lite}") String defaultModel,
            @Value("${platform.llm.gemini.timeout-ms:20000}") long timeoutMs) {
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
                    .connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 8000)))
                    .build();
            this.httpClient = client;
        }
        return client;
    }

    @Override
    public String providerKey() {
        return "GEMINI";
    }

    @Override
    public String displayName() {
        return "Google Gemini";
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
        String effectiveModel = resolveEffectiveModel(modelName);
        if (!isConfigured()) {
            return fallback(effectiveModel, 0);
        }
        GeminiAttempt first = executeGenerate(effectiveModel, messages);
        if (first.modelNotFound()) {
            for (String alt : FALLBACK_MODELS) {
                if (alt.equalsIgnoreCase(effectiveModel)) continue;
                log.info("Retrying Gemini generation with fallback model [{}] after 404 on [{}]", alt, effectiveModel);
                GeminiAttempt retry = executeGenerate(alt, messages);
                if (!retry.result().isFallbackUsed() || !retry.modelNotFound()) {
                    return retry.result();
                }
            }
        }
        return first.result().getContent() != null
                ? first.result()
                : fallback(effectiveModel, System.currentTimeMillis() - start);
    }

    private record GeminiAttempt(LlmGenerationResult result, boolean modelNotFound) {}

    private GeminiAttempt executeGenerate(String effectiveModel, List<LlmChatMessage> messages) {
        long start = System.currentTimeMillis();
        boolean notFound = false;
        try {
            String url = baseUrl + "/v1beta/models/" + URLEncoder.encode(effectiveModel, StandardCharsets.UTF_8)
                    + ":generateContent?key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(buildGeminiPayload(messages))))
                    .build();

            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            long latency = System.currentTimeMillis() - start;
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                String content = extractText(root);
                if (!content.isBlank()) {
                    return new GeminiAttempt(LlmGenerationResult.builder()
                            .providerUsed("GEMINI")
                            .modelUsed(effectiveModel)
                            .content(content.trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build(), false);
                }
            } else {
                notFound = response.statusCode() == 404;
                String errBody = response.body() != null ? response.body() : "";
                if (errBody.length() > 300) errBody = errBody.substring(0, 300) + "...";
                log.warn("Gemini returned HTTP {} for model={}: {}", response.statusCode(), effectiveModel, errBody);
            }
        } catch (Exception ex) {
            log.warn("Gemini generation failed for model={}: {}", effectiveModel, ex.getMessage());
        }
        return new GeminiAttempt(fallback(effectiveModel, System.currentTimeMillis() - start), notFound);
    }

    @Override
    public LlmGenerationResult generateStream(
            String modelName, List<LlmChatMessage> messages, Consumer<String> onToken) {
        long start = System.currentTimeMillis();
        String effectiveModel = resolveEffectiveModel(modelName);
        if (!isConfigured()) {
            return fallback(effectiveModel, 0);
        }
        GeminiAttempt first = executeGenerateStream(effectiveModel, messages, onToken);
        if (first.modelNotFound()) {
            for (String alt : FALLBACK_MODELS) {
                if (alt.equalsIgnoreCase(effectiveModel)) continue;
                log.info("Retrying Gemini stream with fallback model [{}] after 404 on [{}]", alt, effectiveModel);
                GeminiAttempt retry = executeGenerateStream(alt, messages, onToken);
                if (!retry.result().isFallbackUsed() || !retry.modelNotFound()) {
                    return retry.result();
                }
            }
        }
        return first.result().getContent() != null
                ? first.result()
                : fallback(effectiveModel, System.currentTimeMillis() - start);
    }

    private GeminiAttempt executeGenerateStream(
            String effectiveModel, List<LlmChatMessage> messages, Consumer<String> onToken) {
        long start = System.currentTimeMillis();
        StringBuilder fullContent = new StringBuilder();
        boolean notFound = false;
        try {
            String url = baseUrl + "/v1beta/models/" + URLEncoder.encode(effectiveModel, StandardCharsets.UTF_8)
                    + ":streamGenerateContent?alt=sse&key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(buildGeminiPayload(messages))))
                    .build();

            HttpResponse<InputStream> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (!line.startsWith("data:")) continue;
                        String json = line.substring(5).trim();
                        if (json.isEmpty() || "[DONE]".equals(json)) continue;
                        String token = extractText(objectMapper.readTree(json));
                        if (!token.isEmpty()) {
                            fullContent.append(token);
                            onToken.accept(token);
                        }
                    }
                }
                long latency = System.currentTimeMillis() - start;
                if (!fullContent.isEmpty()) {
                    log.info("Gemini stream [{}] completed in {}ms", effectiveModel, latency);
                    return new GeminiAttempt(LlmGenerationResult.builder()
                            .providerUsed("GEMINI")
                            .modelUsed(effectiveModel)
                            .content(fullContent.toString().trim())
                            .fallbackUsed(false)
                            .latencyMs(latency)
                            .build(), false);
                }
            } else {
                notFound = response.statusCode() == 404;
                String errBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
                if (errBody.length() > 300) errBody = errBody.substring(0, 300) + "...";
                log.warn("Gemini stream returned HTTP {} for model={}: {}", response.statusCode(), effectiveModel, errBody);
            }
        } catch (Exception ex) {
            log.warn("Gemini stream failed for model={}: {}", effectiveModel, ex.getMessage());
        }
        return new GeminiAttempt(fallback(effectiveModel, System.currentTimeMillis() - start), notFound);
    }

    private String resolveEffectiveModel(String requested) {
        if (requested == null || requested.isBlank()) {
            return defaultModel;
        }
        String trimmed = requested.trim();
        return trimmed.toLowerCase().contains("gemini") ? trimmed : defaultModel;
    }

    private Map<String, Object> buildGeminiPayload(List<LlmChatMessage> messages) {
        StringBuilder systemText = new StringBuilder();
        List<Map<String, Object>> contents = new ArrayList<>();
        for (LlmChatMessage msg : messages) {
            if ("system".equalsIgnoreCase(msg.getRole())) {
                if (!systemText.isEmpty()) systemText.append("\n\n");
                systemText.append(msg.getContent());
            } else {
                String geminiRole = "assistant".equalsIgnoreCase(msg.getRole()) ? "model" : "user";
                contents.add(Map.of(
                        "role", geminiRole,
                        "parts", List.of(Map.of("text", msg.getContent() != null ? msg.getContent() : ""))
                ));
            }
        }
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", 0.2);
        generationConfig.put("maxOutputTokens", 300);

        Map<String, Object> payload = new LinkedHashMap<>();
        if (!systemText.isEmpty()) {
            payload.put("system_instruction", Map.of("parts", List.of(Map.of("text", systemText.toString()))));
        }
        payload.put("contents", contents);
        payload.put("generationConfig", generationConfig);
        return payload;
    }

    private String extractText(JsonNode root) {
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        if (!parts.isArray()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : parts) {
            if (part.path("thought").asBoolean(false)) {
                continue;
            }
            String text = part.path("text").asText("");
            if (!text.isEmpty()) {
                sb.append(text);
            }
        }
        return sb.toString();
    }

    private LlmGenerationResult fallback(String model, long latency) {
        return LlmGenerationResult.builder()
                .providerUsed("GEMINI")
                .modelUsed(model)
                .content(null)
                .fallbackUsed(true)
                .latencyMs(latency)
                .build();
    }
}
