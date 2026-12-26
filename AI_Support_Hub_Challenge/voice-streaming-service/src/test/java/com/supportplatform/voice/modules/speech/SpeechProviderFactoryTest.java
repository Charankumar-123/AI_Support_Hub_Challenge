package com.supportplatform.voice.modules.speech;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpeechProviderFactoryTest {

    @Test
    void autoModeRoutesEnglishToDeepgramAndIndicToConfiguredIndicPrimary() {
        SpeechToTextStrategy deepgram = mockStt("DEEPGRAM", true);
        SpeechToTextStrategy localAi4b = mockStt("AI4BHARAT_LOCAL", true);
        SpeechToTextStrategy sarvam = mockStt("SARVAM", true);
        SpeechToTextStrategy bhashini = mockStt("BHASHINI", true);

        SttProviderFactory factory = new SttProviderFactory(
                List.of(deepgram, localAi4b, sarvam, bhashini), "AUTO", "AI4BHARAT_LOCAL");

        assertThat(factory.resolveForLanguage("en").providerName()).isEqualTo("DEEPGRAM");
        assertThat(factory.resolveForLanguage("ta-IN").providerName()).isEqualTo("AI4BHARAT_LOCAL");
        assertThat(factory.resolveForLanguage("hi-IN").providerName()).isEqualTo("AI4BHARAT_LOCAL");
    }

    @Test
    void autoModeFailsOverGracefullyWhenLocalAi4BharatIsOffline() {
        SpeechToTextStrategy deepgram = mockStt("DEEPGRAM", true);
        SpeechToTextStrategy localAi4b = mockStt("AI4BHARAT_LOCAL", false);
        SpeechToTextStrategy sarvam = mockStt("SARVAM", true);
        SpeechToTextStrategy bhashini = mockStt("BHASHINI", true);

        SttProviderFactory factory = new SttProviderFactory(
                List.of(deepgram, localAi4b, sarvam, bhashini), "AUTO", "AI4BHARAT_LOCAL");

        assertThat(factory.resolveForLanguage("kn-IN").providerName()).isEqualTo("SARVAM");
        assertThat(factory.resolveFailover("SARVAM", "kn-IN")).isPresent()
                .get().extracting(SpeechToTextStrategy::providerName).isEqualTo("BHASHINI");

        SttProviderFactory deepgramOnlyIndicTest = new SttProviderFactory(
                List.of(deepgram, mockStt("AI4BHARAT_LOCAL", false)), "AUTO", "AI4BHARAT_LOCAL");
        assertThat(deepgramOnlyIndicTest.resolveFailover("AI4BHARAT_LOCAL", "te-IN")).isEmpty();
    }

    @Test
    void globalModeOverridesAutoRoutingForAllLanguages() {
        TextToSpeechStrategy deepgram = mockTts("DEEPGRAM", true);
        TextToSpeechStrategy sarvam = mockTts("SARVAM", true);

        TtsProviderFactory factory = new TtsProviderFactory(
                List.of(deepgram, sarvam), "SARVAM", "AI4BHARAT_LOCAL");

        assertThat(factory.resolveForLanguage("en").providerName()).isEqualTo("SARVAM");
        assertThat(factory.resolveForLanguage("hi-IN").providerName()).isEqualTo("SARVAM");
    }

    private SpeechToTextStrategy mockStt(String name, boolean configured) {
        SpeechToTextStrategy s = mock(SpeechToTextStrategy.class);
        when(s.providerName()).thenReturn(name);
        when(s.isConfigured()).thenReturn(configured);
        return s;
    }

    private TextToSpeechStrategy mockTts(String name, boolean configured) {
        TextToSpeechStrategy s = mock(TextToSpeechStrategy.class);
        when(s.providerName()).thenReturn(name);
        when(s.isConfigured()).thenReturn(configured);
        return s;
    }
}
