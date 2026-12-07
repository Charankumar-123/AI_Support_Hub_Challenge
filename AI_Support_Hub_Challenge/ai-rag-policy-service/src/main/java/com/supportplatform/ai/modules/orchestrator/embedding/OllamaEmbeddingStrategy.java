package com.supportplatform.ai.modules.orchestrator.embedding;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Local Ollama embedding provider (default: nomic-embed-text, 768 dimensions).
 * Ultra-fast (~15-40ms), 100% free, zero rate limits, keeps tenant KB data local.
 */
@Slf4j
@Component
@Order(10)
public class OllamaEmbeddingStrategy implements EmbeddingProviderStrategy {

    private static final int DIMENSIONS = 768;

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String model;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public OllamaEmbeddingStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.llm.ollama.base-url:http://127.0.0.1:11434}") String baseUrl,
            @Value("${platform.rag.embedding.ollama-model:nomic-embed-text}") String model,
            @Value("${platform.rag.embedding.timeout-ms:3000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
        this.timeoutMs = Math.max(500L, timeoutMs);
    }

    private HttpClient client() {
        HttpClient c = this.httpClient;
        if (c == null) {
            c = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 1500))).build();
            this.httpClient = c;
        }
        return c;
    }

    @Override
    public String providerKey() {
        return "OLLAMA";
    }

    @Override
    public boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank() && model != null && !model.isBlank();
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
            String payload = objectMapper.writeValueAsString(Map.of(
                    "model", model,
                    "input", text.length() > 2000 ? text.substring(0, 2000) : text
            ));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/embed"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode arr = root.path("embeddings").path(0);
                if (arr.isArray() && arr.size() == DIMENSIONS) {
                    float[] vec = new float[DIMENSIONS];
                    for (int i = 0; i < DIMENSIONS; i++) {
                        vec[i] = (float) arr.get(i).asDouble();
                    }
                    return vec;
                }
            } else {
                log.debug("Ollama embed [{}] returned HTTP {}", model, response.statusCode());
            }
        } catch (Exception ex) {
            log.debug("Ollama embed [{}] unavailable: {}", model, ex.getMessage());
        }
        return new float[0];
    }
}
