package com.supportplatform.voice.modules.speech.normalizer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SpokenTextNormalizerTest {

    private final SpokenTextNormalizer normalizer = new SpokenTextNormalizer(List.of(
            new MarkdownStripperRule(),
            new BulletListToSpeechRule(),
            new SymbolAndUnitNormalizerRule()
    ));

    @Test
    void stripsMarkdownAndConvertsInlineBulletsToNaturalSpeech() {
        String raw = "[FAQ · Services] You can expect **great** services: * High-Speed Wi-Fi * 24/7 Support * Dining & Lounge";
        String spoken = normalizer.normalizeForSpeech(raw);

        assertThat(spoken)
                .doesNotContain("[FAQ")
                .doesNotContain("*")
                .contains("great services: High-Speed Wi-Fi, 24 hours a day, 7 days a week Support, Dining and Lounge");
    }

    @Test
    void normalizesCurrencySymbolsAndMultiLineLists() {
        String raw = "Our plans:\n- Starter at ₹4,500\n- Pro at $99\n- Enterprise at €199";
        String spoken = normalizer.normalizeForSpeech(raw);

        assertThat(spoken)
                .contains("4,500 rupees")
                .contains("99 dollars")
                .contains("199 euros")
                .doesNotContain("\n")
                .doesNotContain("- ");
    }

    @Test
    void handlesBlankAndNullGracefully() {
        assertThat(normalizer.normalizeForSpeech(null)).isEmpty();
        assertThat(normalizer.normalizeForSpeech("   ")).isEmpty();
        assertThat(normalizer.normalizeForSpeech("Hello <bos>404 <eos>world", "ta-IN"))
                .doesNotContain("<bos>")
                .doesNotContain("<eos>");
    }
}
