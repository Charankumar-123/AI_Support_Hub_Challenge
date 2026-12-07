package com.supportplatform.voice.modules.speech.normalizer;

/**
 * Chain-of-Responsibility rule for converting raw LLM text into clean, natural spoken text
 * suitable for real-time Text-to-Speech synthesis across any tenant domain.
 */
@FunctionalInterface
public interface SpokenTextRule {
    String apply(String text);

    default String apply(String text, String languageCode) {
        return apply(text);
    }
}
