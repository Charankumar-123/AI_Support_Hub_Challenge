package com.supportplatform.voice.modules.speech;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Strategy Factory for Speech-to-Text across DEEPGRAM, SARVAM, BHASHINI, and AI4BHARAT_LOCAL.
 * Supports AUTO language-aware routing (English -> Deepgram, Indic -> configured Indic primary)
 * or single-provider global override, with automatic failover.
 */
@Component
public class SttProviderFactory {

    private final Map<String, SpeechToTextStrategy> strategies = new LinkedHashMap<>();
    private volatile String mode;
    private volatile String indicPrimary;

    public SttProviderFactory(
            List<SpeechToTextStrategy> strategyList,
            @Value("${platform.voice.speech.mode:AUTO}") String mode,
            @Value("${platform.voice.speech.indic-primary:AI4BHARAT_LOCAL}") String indicPrimary) {
        if (strategyList != null) {
            for (SpeechToTextStrategy s : strategyList) {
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
        SpeechToTextStrategy s = strategies.get(providerKey.toUpperCase());
        return s != null && s.isConfigured();
    }

    public SpeechToTextStrategy resolveForLanguage(String languageCode) {
        if (!"AUTO".equals(mode)) {
            SpeechToTextStrategy forced = strategies.get(mode);
            if (forced != null && forced.isConfigured()) {
                return forced;
            }
        }
        boolean isIndic = isIndicLanguage(languageCode);
        List<String> priorityOrder = isIndic
                ? List.of(indicPrimary, "AI4BHARAT_LOCAL", "SARVAM", "BHASHINI", "DEEPGRAM")
                : List.of("DEEPGRAM", indicPrimary, "SARVAM", "AI4BHARAT_LOCAL", "BHASHINI");

        for (String key : priorityOrder) {
            SpeechToTextStrategy candidate = strategies.get(key);
            if (candidate != null && candidate.isConfigured()) {
                return candidate;
            }
        }
        return strategies.getOrDefault("DEEPGRAM", strategies.values().stream().findFirst().orElse(null));
    }

    public Optional<SpeechToTextStrategy> resolveFailover(String failedProvider, String languageCode) {
        boolean isIndic = isIndicLanguage(languageCode);
        // Never fail over Indic voice calls (Telugu/Tamil/Hindi/etc.) to English-only Deepgram STT
        List<String> order = isIndic
                ? List.of("AI4BHARAT_LOCAL", "SARVAM", "BHASHINI")
                : List.of("DEEPGRAM", "SARVAM", "AI4BHARAT_LOCAL", "BHASHINI");
        for (String key : order) {
            if (key.equalsIgnoreCase(failedProvider)) continue;
            SpeechToTextStrategy candidate = strategies.get(key);
            if (candidate != null && candidate.isConfigured()) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    public boolean hasAnyConfiguredProvider() {
        return strategies.values().stream().anyMatch(SpeechToTextStrategy::isConfigured);
    }

    public static boolean isIndicLanguage(String languageCode) {
        if (languageCode == null || languageCode.isBlank()) {
            return false;
        }
        String lower = languageCode.trim().toLowerCase();
        return !(lower.equals("auto") || lower.equals("en") || lower.startsWith("en-"));
    }
}
