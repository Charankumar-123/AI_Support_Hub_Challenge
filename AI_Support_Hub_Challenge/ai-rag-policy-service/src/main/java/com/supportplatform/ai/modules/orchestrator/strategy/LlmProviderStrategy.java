package com.supportplatform.ai.modules.orchestrator.strategy;

import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult;

import java.util.List;
import java.util.function.Consumer;

/**
 * Strategy interface for pluggable LLM providers (Ollama primary, OpenAI / Groq optional).
 * Supports both synchronous generation and real-time token streaming for voice pipelines.
 */
public interface LlmProviderStrategy {

    String providerKey();

    default String displayName() {
        return providerKey();
    }

    default String defaultModel() {
        return "";
    }

    boolean isConfigured();

    LlmGenerationResult generate(String modelName, List<LlmChatMessage> messages);

    default LlmGenerationResult generateStream(
            String modelName, List<LlmChatMessage> messages, Consumer<String> onToken) {
        LlmGenerationResult result = generate(modelName, messages);
        if (result.getContent() != null && !result.getContent().isBlank()) {
            onToken.accept(result.getContent());
        }
        return result;
    }
}
