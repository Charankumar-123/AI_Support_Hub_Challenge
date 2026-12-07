package com.supportplatform.voice.modules.speech;

public interface SpeechToTextStrategy {
    String providerName();
    boolean isConfigured();
    String transcribeAudio(byte[] audioBytes, String contentType);

    default boolean supportsLanguage(String languageCode) {
        return true;
    }

    default String transcribeAudio(byte[] audioBytes, String contentType, String languageCode) {
        return transcribeAudio(audioBytes, contentType);
    }
}
