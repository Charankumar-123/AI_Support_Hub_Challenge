package com.supportplatform.voice.modules.speech;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Local self-hosted AI4Bharat ASR strategy calling the local FastAPI sidecar (scripts/ai4bharat-local).
 * Caches /health status for 30s so unavailable local sidecars fail over cleanly with 0ms overhead.
 */
@Slf4j
@Component
public class Ai4BharatLocalSttStrategy implements SpeechToTextStrategy {

    private static final long HEALTH_TTL_MS = 30_000L;

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final boolean enabled;
    private final long timeoutMs;
    private volatile HttpClient httpClient;
    private volatile boolean lastHealthOk;
    private volatile long lastHealthCheckMs;

    public Ai4BharatLocalSttStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.voice.ai4bharat-local.base-url:http://127.0.0.1:8095}") String baseUrl,
            @Value("${platform.voice.ai4bharat-local.enabled:true}") boolean enabled,
            @Value("${platform.voice.ai4bharat-local.timeout-ms:15000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.enabled = enabled;
        this.timeoutMs = timeoutMs;
    }

    private HttpClient client() {
        HttpClient c = this.httpClient;
        if (c == null) {
            // Force HTTP/1.1 because uvicorn does not support HTTP/2 cleartext (h2c) upgrade headers
            c = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofMillis(1500))
                    .build();
            this.httpClient = c;
        }
        return c;
    }

    @Override
    public String providerName() {
        return "AI4BHARAT_LOCAL";
    }

    @Override
    public boolean isConfigured() {
        if (!enabled || baseUrl.isBlank()) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - lastHealthCheckMs < HEALTH_TTL_MS) {
            return lastHealthOk;
        }
        lastHealthCheckMs = now;
        try {
            HttpRequest ping = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/health"))
                    .timeout(Duration.ofMillis(800))
                    .GET()
                    .build();
            HttpResponse<Void> res = client().send(ping, HttpResponse.BodyHandlers.discarding());
            lastHealthOk = res.statusCode() >= 200 && res.statusCode() < 300;
        } catch (Exception ex) {
            lastHealthOk = false;
        }
        return lastHealthOk;
    }

    @Override
    public String transcribeAudio(byte[] audioBytes, String contentType) {
        return transcribeAudio(audioBytes, contentType, "hi");
    }

    @Override
    public String transcribeAudio(byte[] audioBytes, String contentType, String languageCode) {
        if (audioBytes == null || audioBytes.length == 0 || !isConfigured()) {
            return "";
        }
        try {
            String lang = BhashiniSttStrategy.toIso2(languageCode);
            String url = baseUrl + "/v1/stt?language=" + URLEncoder.encode(lang, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", contentType != null ? contentType : "audio/wav")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(audioBytes))
                    .build();

            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return objectMapper.readTree(response.body()).path("transcript").asText("").trim();
            }
            log.warn("Local AI4Bharat STT returned HTTP {}", response.statusCode());
        } catch (Exception ex) {
            lastHealthOk = false;
            log.warn("Local AI4Bharat STT failed: {}", ex.getMessage());
        }
        return "";
    }
}
