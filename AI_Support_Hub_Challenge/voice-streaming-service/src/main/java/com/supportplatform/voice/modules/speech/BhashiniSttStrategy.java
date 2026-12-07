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
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Digital India Bhashini Cloud ASR strategy (powered by AI4Bharat models via ULCA pipeline compute API).
 */
@Slf4j
@Component
public class BhashiniSttStrategy implements SpeechToTextStrategy {

    private final ObjectMapper objectMapper;
    private final String inferenceUrl;
    private final String inferenceKey;
    private final String asrServiceId;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public BhashiniSttStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.voice.bhashini.inference-url:https://dhruva-api.bhashini.gov.in/services/inference/pipeline}") String inferenceUrl,
            @Value("${platform.voice.bhashini.inference-key:}") String inferenceKey,
            @Value("${platform.voice.bhashini.asr-service-id:ai4bharat/conformer-multilingual-dravidian-gpu--t4}") String asrServiceId,
            @Value("${platform.voice.bhashini.timeout-ms:12000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.inferenceUrl = inferenceUrl;
        this.inferenceKey = inferenceKey != null ? inferenceKey.trim() : "";
        this.asrServiceId = asrServiceId;
        this.timeoutMs = timeoutMs;
    }

    private HttpClient client() {
        HttpClient c = this.httpClient;
        if (c == null) {
            c = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 4000))).build();
            this.httpClient = c;
        }
        return c;
    }

    @Override
    public String providerName() {
        return "BHASHINI";
    }

    @Override
    public boolean isConfigured() {
        return !inferenceKey.isBlank() && inferenceUrl != null && !inferenceUrl.isBlank();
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
            String iso2 = toIso2(languageCode);
            Map<String, Object> payload = Map.of(
                    "pipelineTasks", List.of(Map.of(
                            "taskType", "asr",
                            "config", Map.of(
                                    "language", Map.of("sourceLanguage", iso2),
                                    "serviceId", asrServiceId,
                                    "audioFormat", "wav",
                                    "samplingRate", 16000
                            )
                    )),
                    "inputData", Map.of(
                            "audio", List.of(Map.of("audioContent", Base64.getEncoder().encodeToString(audioBytes)))
                    )
            );
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(inferenceUrl))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", inferenceKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                return root.path("pipelineResponse").path(0).path("output").path(0).path("source").asText("").trim();
            }
            log.warn("Bhashini ASR returned HTTP {}", response.statusCode());
        } catch (Exception ex) {
            log.warn("Bhashini ASR failed: {}", ex.getMessage());
        }
        return "";
    }

    static String toIso2(String code) {
        if (code == null || code.isBlank()) return "hi";
        String lower = code.trim().toLowerCase();
        return lower.contains("-") ? lower.substring(0, lower.indexOf('-')) : lower;
    }
}
