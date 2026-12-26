package com.supportplatform.ai.modules.orchestrator.service;

import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LanguageDetectorServiceTest {

    private final LanguageDetectorService detector = new LanguageDetectorService();

    @Test
    void detectsIndianUnicodeScriptsAndExplicitLanguageSwitchRequests() {
        assertThat(detector.resolveEffectiveLanguage("en", "नमस्ते, मुझे सहायता चाहिए", "en")).isEqualTo("hi-IN");
        assertThat(detector.resolveEffectiveLanguage("en", "வணக்கம், உதவி வேண்டும்", "en")).isEqualTo("ta-IN");
        assertThat(detector.resolveEffectiveLanguage("en", "నమస్కారం", "en")).isEqualTo("te-IN");
        assertThat(detector.resolveEffectiveLanguage("en", "ನಮಸ್ಕಾರ", "en")).isEqualTo("kn-IN");
        assertThat(detector.resolveEffectiveLanguage("en", "നമസ്കാരം", "en")).isEqualTo("ml-IN");
        assertThat(detector.resolveEffectiveLanguage("en", "Can we speak in Tamil please?", "en")).isEqualTo("ta-IN");
        assertThat(detector.resolveEffectiveLanguage("ta-IN", "Please switch to English", "en")).isEqualTo("en");
        // Locked Indic call language must not flip to Hindi/Kannada on stray STT script leakage
        assertThat(detector.resolveEffectiveLanguage("te-IN", "तिज़ों ने मातलाडचां", "en")).isEqualTo("te-IN");
        assertThat(detector.resolveEffectiveLanguage("te-IN", "ಸಿರಿ ಸುರು", "en")).isEqualTo("te-IN");
    }

    @Test
    void crossLingualQueryRewriterTranslatesIndicQueryToEnglishForSingleKbRag() {
        ConversationalQueryRewriter rewriter = new ConversationalQueryRewriter(true, 500);
        try {
            LlmProviderStrategy strategy = mock(LlmProviderStrategy.class);
            when(strategy.isConfigured()).thenReturn(true);
            when(strategy.generate(anyString(), anyList())).thenReturn(
                    LlmGenerationResult.builder().content("What are the available support hours?").build());

            String rewritten = rewriter.rewriteForRetrieval(
                    "உங்கள் சேவை நேரம் என்ன?", List.of(), strategy, "test-model", "ta-IN");

            assertThat(rewritten).isEqualTo("What are the available support hours?");
        } finally {
            rewriter.shutdown();
        }
    }
}
