package com.supportplatform.voice.modules.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/**
 * Sarvam AI (Saaras) Speech-to-Text strategy supporting Indian languages & Hinglish/Tanglish code-switching.
 */
@Slf4j
@Component
public class SarvamSttStrategy implements SpeechToTextStrategy {

    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final long timeoutMs;
    private volatile HttpClient httpClient;

    public SarvamSttStrategy(
            ObjectMapper objectMapper,
            @Value("${platform.voice.sarvam.api-key:}") String apiKey,
            @Value("${platform.voice.sarvam.base-url:https://api.sarvam.ai}") String baseUrl,
            @Value("${platform.voice.sarvam.stt-model:saaras:v2}") String model,
            @Value("${platform.voice.sarvam.timeout-ms:10000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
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
    public String transcribeAudio(byte[] audioBytes, String contentType) {
        return transcribeAudio(audioBytes, contentType, "unknown");
    }

    @Override
    public String transcribeAudio(byte[] audioBytes, String contentType, String languageCode) {
        if (audioBytes == null || audioBytes.length == 0 || !isConfigured()) {
            return "";
        }
        try {
            String boundary = "----EdeskSarvam" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            writeTextPart(body, boundary, "model", model);
            if (languageCode != null && !languageCode.isBlank() && !"auto".equalsIgnoreCase(languageCode)) {
                writeTextPart(body, boundary, "language_code", normalizeIndicCode(languageCode));
            }
            writeFilePart(body, boundary, "file", "audio.wav",
                    contentType != null ? contentType : "audio/wav", audioBytes);
            body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/speech-to-text"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("api-subscription-key", apiKey)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                    .build();

            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                return root.path("transcript").asText("").trim();
            }
            log.warn("Sarvam STT returned HTTP {}", response.statusCode());
        } catch (Exception ex) {
            log.warn("Sarvam STT failed: {}", ex.getMessage());
        }
        return "";
    }

    static String normalizeIndicCode(String code) {
        if (code == null || code.isBlank()) return "en-IN";
        String c = code.trim();
        if (c.contains("-")) return c;
        return switch (c.toLowerCase()) {
            case "hi" -> "hi-IN";
            case "ta" -> "ta-IN";
            case "te" -> "te-IN";
            case "kn" -> "kn-IN";
            case "ml" -> "ml-IN";
            case "mr" -> "mr-IN";
            case "bn" -> "bn-IN";
            case "gu" -> "gu-IN";
            case "pa" -> "pa-IN";
            case "or", "od" -> "od-IN";
            default -> "en-IN";
        };
    }

    private void writeTextPart(ByteArrayOutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write((value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private void writeFilePart(ByteArrayOutputStream out, String boundary, String name, String filename,
                               String contentType, byte[] data) throws Exception {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }
}
