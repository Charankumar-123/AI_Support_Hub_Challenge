package com.supportplatform.voice.modules.speech.normalizer;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Domain-agnostic spoken-word normalizer pipeline.
 * Runs all ordered SpokenTextRule beans sequentially before Text-to-Speech synthesis.
 */
@Component
public class SpokenTextNormalizer {

    private final List<SpokenTextRule> rules;

    public SpokenTextNormalizer(List<SpokenTextRule> rules) {
        this.rules = rules != null ? List.copyOf(rules) : List.of();
    }

    public String normalizeForSpeech(String rawText) {
        return normalizeForSpeech(rawText, "en");
    }

    public String normalizeForSpeech(String rawText, String languageCode) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        String current = rawText;
        for (SpokenTextRule rule : rules) {
            current = rule.apply(current, languageCode);
            if (current == null || current.isBlank()) {
                return "";
            }
        }
        return current.trim();
    }
}
