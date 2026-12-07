package com.supportplatform.voice.modules.speech;

public interface TextToSpeechStrategy {
    String providerName();
    boolean isConfigured();
    byte[] synthesizeSpeech(String text, String encoding, int sampleRate);

    default boolean supportsLanguage(String languageCode) {
        return true;
    }

    default byte[] synthesizeSpeech(String text, String encoding, int sampleRate, String languageCode) {
        return synthesizeSpeech(text, encoding, sampleRate);
    }
}
