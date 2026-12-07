package com.supportplatform.voice.modules.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Deepgram Nova-2/Nova-3 Speech-to-Text adapter.
 */
@Slf4j
@Component
public class DeepgramSttStrategy implements SpeechToTextStrategy {

    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public DeepgramSttStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.voice.deepgram.api-key:}") String apiKey,
            @Value("${platform.voice.deepgram.base-url:https://api.deepgram.com}") String baseUrl,
            @Value("${platform.voice.deepgram.stt-model:nova-2}") String model,
            @Value("${platform.voice.deepgram.timeout-ms:8000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
        this.timeoutMs = timeoutMs;
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 3000)))
                    .build();
            this.httpClient = client;
        }
        return client;
    }

    @Override
    public String providerName() {
        return "DEEPGRAM";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public String transcribeAudio(byte[] audioBytes, String contentType) {
        if (audioBytes == null || audioBytes.length == 0 || !isConfigured()) {
            return "";
        }
        try {
            String url = baseUrl + "/v1/listen?model=" + model + "&smart_format=true";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Token " + apiKey)
                    .header("Content-Type", contentType != null ? contentType : "audio/mulaw")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(audioBytes))
                    .build();

            HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                return root.path("results").path("channels").path(0)
                        .path("alternatives").path(0).path("transcript").asText("").trim();
            }
            log.warn("Deepgram STT returned HTTP {}", response.statusCode());
        } catch (Exception ex) {
            log.warn("Deepgram STT call failed: {}", ex.getMessage());
        }
        return "";
    }
}
