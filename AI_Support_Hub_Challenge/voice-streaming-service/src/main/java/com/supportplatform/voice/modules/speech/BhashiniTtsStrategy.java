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
 * Digital India Bhashini Cloud TTS strategy (powered by AI4Bharat voices via ULCA pipeline compute API).
 */
@Slf4j
@Component
public class BhashiniTtsStrategy implements TextToSpeechStrategy {

    private final ObjectMapper objectMapper;
    private final String inferenceUrl;
    private final String inferenceKey;
    private final String ttsServiceId;
    private final String gender;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public BhashiniTtsStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.voice.bhashini.inference-url:https://dhruva-api.bhashini.gov.in/services/inference/pipeline}") String inferenceUrl,
            @Value("${platform.voice.bhashini.inference-key:}") String inferenceKey,
            @Value("${platform.voice.bhashini.tts-service-id:ai4bharat/indic-tts-coqui-misc-gpu--t4}") String ttsServiceId,
            @Value("${platform.voice.bhashini.tts-gender:female}") String gender,
            @Value("${platform.voice.bhashini.timeout-ms:12000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.inferenceUrl = inferenceUrl;
        this.inferenceKey = inferenceKey != null ? inferenceKey.trim() : "";
        this.ttsServiceId = ttsServiceId;
        this.gender = gender;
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
    public byte[] synthesizeSpeech(String text, String encoding, int sampleRate) {
        return synthesizeSpeech(text, encoding, sampleRate, "hi");
    }

    @Override
    public byte[] synthesizeSpeech(String text, String encoding, int sampleRate, String languageCode) {
        if (text == null || text.isBlank() || !isConfigured()) {
            return new byte[0];
        }
        try {
            String iso2 = BhashiniSttStrategy.toIso2(languageCode);
            Map<String, Object> payload = Map.of(
                    "pipelineTasks", List.of(Map.of(
                            "taskType", "tts",
                            "config", Map.of(
                                    "language", Map.of("sourceLanguage", iso2),
                                    "serviceId", ttsServiceId,
                                    "gender", gender,
                                    "samplingRate", sampleRate > 0 ? sampleRate : 16000
                            )
                    )),
                    "inputData", Map.of(
                            "input", List.of(Map.of("source", text))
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
                String b64 = objectMapper.readTree(response.body())
                        .path("pipelineResponse").path(0).path("audio").path(0).path("audioContent").asText("");
                if (!b64.isBlank()) {
                    return Base64.getDecoder().decode(b64);
                }
            } else {
                log.warn("Bhashini TTS returned HTTP {}", response.statusCode());
            }
        } catch (Exception ex) {
            log.warn("Bhashini TTS failed: {}", ex.getMessage());
        }
        return new byte[0];
    }
}
