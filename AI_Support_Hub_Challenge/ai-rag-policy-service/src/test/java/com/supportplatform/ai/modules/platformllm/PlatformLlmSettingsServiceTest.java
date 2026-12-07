package com.supportplatform.ai.modules.platformllm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.modules.orchestrator.strategy.GeminiLlmProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.strategy.GrokLlmProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderFactory;
import com.supportplatform.ai.modules.orchestrator.strategy.OllamaLlmProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.strategy.OpenAiLlmProviderStrategy;
import com.supportplatform.ai.modules.platformllm.entity.PlatformLlmSettingsEntity;
import com.supportplatform.ai.modules.platformllm.repository.PlatformLlmSettingsRepository;
import com.supportplatform.ai.modules.platformllm.service.PlatformLlmSettingsService;
import com.supportplatform.ai.modules.platformllm.service.PlatformLlmSettingsService.UpdatePlatformLlmRequestDto;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlatformLlmSettingsServiceTest {

    @Test
    void blocksUnconfiguredProviderAndHotSwitchesConfiguredProviderImmediately() {
        ObjectMapper mapper = new ObjectMapper();
        var ollama = new OllamaLlmProviderStrategy(mapper, "http://127.0.0.1:11434", "llama3.2:3b", 5000);
        var openAiUnconfigured = new OpenAiLlmProviderStrategy(mapper, "https://api.openai.com", "", "gpt-4o-mini", 5000);
        var geminiConfigured = new GeminiLlmProviderStrategy(mapper, "https://generativelanguage.googleapis.com", "test-gemini-key", "gemini-2.0-flash", 5000);
        var grokUnconfigured = new GrokLlmProviderStrategy(mapper, "https://api.x.ai", "", "grok-3-mini", 5000);

        LlmProviderFactory factory = new LlmProviderFactory(
                List.of(ollama, openAiUnconfigured, geminiConfigured, grokUnconfigured), "OLLAMA");
        PlatformLlmSettingsRepository repo = mock(PlatformLlmSettingsRepository.class);
        when(repo.save(any(PlatformLlmSettingsEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        PlatformLlmSettingsService service = new PlatformLlmSettingsService(repo, factory, "OLLAMA", "");
        assertThat(service.getActiveSelection().providerKey()).isEqualTo("OLLAMA");
        assertThat(service.getSettingsView().getAvailableProviders()).hasSize(4);

        // Unconfigured provider (GROK with blank API key) must be rejected
        assertThrows(ResponseStatusException.class,
                () -> service.updateActiveLlm(new UpdatePlatformLlmRequestDto("GROK", "grok-3-mini"), "admin@edesk.ai"));

        // Configured provider (GEMINI) hot-switches immediately
        var updated = service.updateActiveLlm(
                new UpdatePlatformLlmRequestDto("GEMINI", "gemini-2.5-flash"), "superadmin@edesk.ai");

        assertThat(updated.getActiveProvider()).isEqualTo("GEMINI");
        assertThat(updated.getActiveModel()).isEqualTo("gemini-2.5-flash");
        assertThat(service.resolveActiveStrategy().providerKey()).isEqualTo("GEMINI");
        assertThat(service.getActiveSelection().modelName()).isEqualTo("gemini-2.5-flash");
    }
}
