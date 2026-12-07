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
 * Sarvam AI (Bulbul) Text-to-Speech strategy for natural Indian-language & Indian-English voices.
 */
@Slf4j
@Component
public class SarvamTtsStrategy implements TextToSpeechStrategy {

    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final String speaker;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public SarvamTtsStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.voice.sarvam.api-key:}") String apiKey,
            @Value("${platform.voice.sarvam.base-url:https://api.sarvam.ai}") String baseUrl,
            @Value("${platform.voice.sarvam.tts-model:bulbul:v2}") String model,
            @Value("${platform.voice.sarvam.tts-speaker:anushka}") String speaker,
            @Value("${platform.voice.sarvam.timeout-ms:10000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
        this.speaker = speaker;
        this.timeoutMs = timeoutMs;
    }

    private HttpClient client() {
        HttpClient c = this.httpClient;
        if (c == null) {
            c = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 3500))).build();
            this.httpClient = c;
        }
        return c;
    }

    @Override
    public String providerName() {
        return "SARVAM";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public byte[] synthesizeSpeech(String text, String encoding, int sampleRate) {
        return synthesizeSpeech(text, encoding, sampleRate, "en-IN");
    }

    @Override
    public byte[] synthesizeSpeech(String text, String encoding, int sampleRate, String languageCode) {
        if (text == null || text.isBlank() || !isConfigured()) {
            return new byte[0];
        }
        try {
            String targetLang = SarvamSttStrategy.normalizeIndicCode(languageCode);
            String payload = objectMapper.writeValueAsString(Map.of(
                    "inputs", List.of(text),
                    "target_language_code", targetLang,
                    "speaker", speaker,
                    "model", model,
                    "speech_sample_rate", sampleRate > 0 ? sampleRate : 16000
            ));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/text-to-speech"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode audios = objectMapper.readTree(response.body()).path("audios");
                if (audios.isArray() && !audios.isEmpty()) {
                    return Base64.getDecoder().decode(audios.get(0).asText(""));
                }
            } else {
                log.warn("Sarvam TTS returned HTTP {}", response.statusCode());
            }
        } catch (Exception ex) {
            log.warn("Sarvam TTS failed: {}", ex.getMessage());
        }
        return new byte[0];
    }
}
