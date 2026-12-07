package com.supportplatform.ai.modules.orchestrator.embedding;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Cloud Google Gemini embedding provider fallback (768 dimensions via outputDimensionality).
 */
@Slf4j
@Component
@Order(20)
public class GeminiEmbeddingStrategy implements EmbeddingProviderStrategy {

    private static final int DIMENSIONS = 768;

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public GeminiEmbeddingStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.llm.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl,
            @Value("${platform.llm.gemini.api-key:}") String apiKey,
            @Value("${platform.rag.embedding.gemini-model:text-embedding-004}") String model,
            @Value("${platform.rag.embedding.timeout-ms:4000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model;
        this.timeoutMs = Math.max(1000L, timeoutMs);
    }

    private HttpClient client() {
        HttpClient c = this.httpClient;
        if (c == null) {
            c = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 2500))).build();
            this.httpClient = c;
        }
        return c;
    }

    @Override
    public String providerKey() {
        return "GEMINI";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank() && model != null && !model.isBlank();
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    @Override
    public float[] embed(String text) {
        if (!isConfigured() || text == null || text.isBlank()) {
            return new float[0];
        }
        try {
            String trimmed = text.length() > 2000 ? text.substring(0, 2000) : text;
            String url = baseUrl + "/v1beta/models/" + URLEncoder.encode(model, StandardCharsets.UTF_8)
                    + ":embedContent?key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
            String payload = objectMapper.writeValueAsString(Map.of(
                    "content", Map.of("parts", List.of(Map.of("text", trimmed))),
                    "outputDimensionality", DIMENSIONS
            ));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode values = objectMapper.readTree(response.body()).path("embedding").path("values");
                if (values.isArray() && values.size() == DIMENSIONS) {
                    float[] vec = new float[DIMENSIONS];
                    for (int i = 0; i < DIMENSIONS; i++) {
                        vec[i] = (float) values.get(i).asDouble();
                    }
                    return vec;
                }
            }
        } catch (Exception ex) {
            log.debug("Gemini embed [{}] unavailable: {}", model, ex.getMessage());
        }
        return new float[0];
    }
}
