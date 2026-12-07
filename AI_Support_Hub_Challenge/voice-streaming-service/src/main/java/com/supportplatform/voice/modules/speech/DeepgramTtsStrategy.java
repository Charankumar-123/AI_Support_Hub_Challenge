package com.supportplatform.voice.modules.speech;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Deepgram Aura-2 Text-to-Speech adapter supporting mulaw 8kHz (Twilio/Exotel) and mp3/linear16 (Browser).
 */
@Slf4j
@Component
public class DeepgramTtsStrategy implements TextToSpeechStrategy {

    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public DeepgramTtsStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.voice.deepgram.api-key:}") String apiKey,
            @Value("${platform.voice.deepgram.base-url:https://api.deepgram.com}") String baseUrl,
            @Value("${platform.voice.deepgram.tts-model:aura-asteria-en}") String model,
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
    public byte[] synthesizeSpeech(String text, String encoding, int sampleRate) {
        if (text == null || text.isBlank() || !isConfigured()) {
            return new byte[0];
        }
        try {
            String enc = (encoding != null && !encoding.isBlank()) ? encoding : "mulaw";
            int rate = sampleRate > 0 ? sampleRate : 8000;
            String url = baseUrl + "/v1/speak?model=" + model + "&encoding=" + enc;
            if (!"mp3".equalsIgnoreCase(enc)) {
                url += "&sample_rate=" + rate;
            }
            String payload = objectMapper.writeValueAsString(Map.of("text", text));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Token " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<byte[]> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
            log.warn("Deepgram TTS returned HTTP {}", response.statusCode());
        } catch (Exception ex) {
            log.warn("Deepgram TTS call failed: {}", ex.getMessage());
        }
        return new byte[0];
    }
}
