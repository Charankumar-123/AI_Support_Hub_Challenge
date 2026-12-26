package com.supportplatform.ai.modules.orchestrator.strategy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Factory resolving the active LlmProviderStrategy (OLLAMA primary, OPENAI optional).
 */
@Component
public class LlmProviderFactory {

    private final Map<String, LlmProviderStrategy> strategiesByKey;
    private final String defaultProvider;

    public LlmProviderFactory(
            List<LlmProviderStrategy> strategies,
            @Value("${platform.llm.default-provider:OLLAMA}") String defaultProvider) {
        this.strategiesByKey = strategies.stream()
                .collect(Collectors.toMap(s -> s.providerKey().toUpperCase(), Function.identity()));
        this.defaultProvider = defaultProvider != null ? defaultProvider.trim().toUpperCase() : "OLLAMA";
    }

    public Collection<LlmProviderStrategy> getAllStrategies() {
        return strategiesByKey.values();
    }

    public Optional<LlmProviderStrategy> findExact(String providerKey) {
        if (providerKey == null || providerKey.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(strategiesByKey.get(providerKey.trim().toUpperCase()));
    }

    public LlmProviderStrategy resolve(String requestedProvider) {
        String key = normalizeProvider(requestedProvider);
        LlmProviderStrategy strategy = strategiesByKey.get(key);
        if (strategy != null && strategy.isConfigured()) {
            return strategy;
        }
        LlmProviderStrategy fallback = strategiesByKey.getOrDefault(defaultProvider, strategiesByKey.get("OLLAMA"));
        if (fallback != null && fallback.isConfigured()) {
            return fallback;
        }
        return strategiesByKey.values().stream()
                .filter(LlmProviderStrategy::isConfigured)
                .findFirst()
                .orElseGet(() -> fallback != null ? fallback : strategiesByKey.values().iterator().next());
    }

    private String normalizeProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            return defaultProvider;
        }
        String upper = provider.trim().toUpperCase();
        if (upper.contains("OPENAI") || upper.contains("GPT")) {
            return "OPENAI";
        }
        if (upper.contains("GEMINI") || upper.contains("GOOGLE")) {
            return "GEMINI";
        }
        if (upper.contains("GROK") || upper.contains("XAI")) {
            return "GROK";
        }
        if (upper.contains("OLLAMA") || upper.contains("LLAMA") || upper.contains("LOCAL")) {
            return "OLLAMA";
        }
        return strategiesByKey.containsKey(upper) ? upper : defaultProvider;
    }
}
