package com.supportplatform.ai.modules.orchestrator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.modules.orchestrator.strategy.GeminiLlmProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderFactory;
import com.supportplatform.ai.modules.orchestrator.strategy.OllamaLlmProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.strategy.OpenAiLlmProviderStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LlmProviderFactoryTest {

    @Test
    void shouldDefaultToOllamaAndFallbackWhenOpenAiKeyIsMissing() {
        ObjectMapper mapper = new ObjectMapper();
        var ollama = new OllamaLlmProviderStrategy(mapper, "http://localhost:11434", "llama3.1", 2000);
        var openAiUnconfigured = new OpenAiLlmProviderStrategy(mapper, "https://api.openai.com", "", "gpt-4o-mini", 2000);

        LlmProviderFactory factory = new LlmProviderFactory(List.of(ollama, openAiUnconfigured), "OLLAMA");

        assertThat(factory.resolve(null).providerKey()).isEqualTo("OLLAMA");
        assertThat(factory.resolve("OLLAMA").providerKey()).isEqualTo("OLLAMA");
        // Without OPENAI_API_KEY configured, factory gracefully resolves to primary OLLAMA
        assertThat(factory.resolve("OPENAI").providerKey()).isEqualTo("OLLAMA");
    }

    @Test
    void shouldResolveOpenAiWhenApiKeyIsConfigured() {
        ObjectMapper mapper = new ObjectMapper();
        var ollama = new OllamaLlmProviderStrategy(mapper, "http://localhost:11434", "llama3.1", 2000);
        var openAiConfigured = new OpenAiLlmProviderStrategy(mapper, "https://api.openai.com", "sk-test-demo-key", "gpt-4o-mini", 2000);

        LlmProviderFactory factory = new LlmProviderFactory(List.of(ollama, openAiConfigured), "OLLAMA");

        assertThat(factory.resolve("OPENAI").providerKey()).isEqualTo("OPENAI");
        assertThat(factory.resolve("OLLAMA").providerKey()).isEqualTo("OLLAMA");
    }

    @Test
    void shouldSkipDisabledOllamaAndResolveGemini() {
        ObjectMapper mapper = new ObjectMapper();
        var disabledOllama = new OllamaLlmProviderStrategy(mapper, "http://localhost:11434", "llama3:latest", 2000, false);
        var gemini = new GeminiLlmProviderStrategy(mapper, "https://generativelanguage.googleapis.com", "test-key", "gemini-2.5-flash", 5000);

        LlmProviderFactory factory = new LlmProviderFactory(List.of(disabledOllama, gemini), "GEMINI");

        assertThat(disabledOllama.isConfigured()).isFalse();
        assertThat(factory.resolve("OLLAMA").providerKey()).isEqualTo("GEMINI");
        assertThat(factory.resolve(null).providerKey()).isEqualTo("GEMINI");
    }
}
