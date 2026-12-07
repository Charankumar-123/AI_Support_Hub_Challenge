package com.supportplatform.voice.modules.speech;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Strategy Factory for Text-to-Speech across DEEPGRAM, SARVAM, BHASHINI, and AI4BHARAT_LOCAL.
 * Supports AUTO language-aware routing (English -> Deepgram, Indic -> configured Indic primary)
 * or single-provider global override, with automatic failover.
 */
@Component
public class TtsProviderFactory {

    private final Map<String, TextToSpeechStrategy> strategies = new LinkedHashMap<>();
    private volatile String mode;
    private volatile String indicPrimary;

    public TtsProviderFactory(
            List<TextToSpeechStrategy> strategyList,
            @Value("${platform.voice.speech.mode:AUTO}") String mode,
            @Value("${platform.voice.speech.indic-primary:AI4BHARAT_LOCAL}") String indicPrimary) {
        if (strategyList != null) {
            for (TextToSpeechStrategy s : strategyList) {
                String key = (s.providerName() != null && !s.providerName().isBlank())
                        ? s.providerName().toUpperCase()
                        : "DEEPGRAM";
                strategies.put(key, s);
            }
        }
        this.mode = mode != null ? mode.trim().toUpperCase() : "AUTO";
        this.indicPrimary = indicPrimary != null ? indicPrimary.trim().toUpperCase() : "AI4BHARAT_LOCAL";
    }

    public String getMode() {
        return mode;
    }

    public String getIndicPrimary() {
        return indicPrimary;
    }

    public void updateRouting(String newMode, String newIndicPrimary) {
        if (newMode != null && !newMode.isBlank()) {
            this.mode = newMode.trim().toUpperCase();
        }
        if (newIndicPrimary != null && !newIndicPrimary.isBlank()) {
            this.indicPrimary = newIndicPrimary.trim().toUpperCase();
        }
    }

    public boolean isProviderReady(String providerKey) {
        TextToSpeechStrategy s = strategies.get(providerKey.toUpperCase());
        return s != null && s.isConfigured();
    }

    public TextToSpeechStrategy resolveForLanguage(String languageCode) {
        if (!"AUTO".equals(mode)) {
            TextToSpeechStrategy forced = strategies.get(mode);
            if (forced != null && forced.isConfigured()) {
                return forced;
            }
        }
        boolean isIndic = SttProviderFactory.isIndicLanguage(languageCode);
        List<String> priorityOrder = isIndic
                ? List.of(indicPrimary, "AI4BHARAT_LOCAL", "SARVAM", "BHASHINI")
                : List.of("DEEPGRAM", indicPrimary, "SARVAM", "AI4BHARAT_LOCAL", "BHASHINI");

        for (String key : priorityOrder) {
            TextToSpeechStrategy candidate = strategies.get(key);
            if (candidate != null && candidate.isConfigured()) {
                return candidate;
            }
        }
        return isIndic ? null : strategies.getOrDefault("DEEPGRAM", strategies.values().stream().findFirst().orElse(null));
    }

    public Optional<TextToSpeechStrategy> resolveFailover(String failedProvider, String languageCode) {
        boolean isIndic = SttProviderFactory.isIndicLanguage(languageCode);
        // Never fail over Indic scripts (Tamil/Hindi/etc.) to English-only Deepgram Aura TTS
        List<String> order = isIndic
                ? List.of("AI4BHARAT_LOCAL", "SARVAM", "BHASHINI")
                : List.of("DEEPGRAM", "SARVAM", "AI4BHARAT_LOCAL", "BHASHINI");
        for (String key : order) {
            if (key.equalsIgnoreCase(failedProvider)) continue;
            TextToSpeechStrategy candidate = strategies.get(key);
            if (candidate != null && candidate.isConfigured()) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    public byte[] synthesizeWithFailover(String text, String encoding, int sampleRate, String languageCode) {
        TextToSpeechStrategy primary = resolveForLanguage(languageCode);
        if (primary == null || !primary.isConfigured()) {
            return new byte[0];
        }
        byte[] audio = primary.synthesizeSpeech(text, encoding, sampleRate, languageCode);
        if (audio == null || audio.length == 0) {
            audio = primary.synthesizeSpeech(text, encoding, sampleRate);
        }
        if (audio != null && audio.length > 0) {
            return audio;
        }
        Optional<TextToSpeechStrategy> failover = resolveFailover(primary.providerName(), languageCode);
        if (failover.isPresent()) {
            byte[] fallbackAudio = failover.get().synthesizeSpeech(text, encoding, sampleRate, languageCode);
            return fallbackAudio != null ? fallbackAudio : new byte[0];
        }
        return new byte[0];
    }

    public boolean hasAnyConfiguredProvider() {
        return strategies.values().stream().anyMatch(TextToSpeechStrategy::isConfigured);
    }
}
