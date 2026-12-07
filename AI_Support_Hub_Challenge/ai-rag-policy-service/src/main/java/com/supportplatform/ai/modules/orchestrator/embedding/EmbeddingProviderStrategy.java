package com.supportplatform.ai.modules.orchestrator.embedding;

/**
 * Vendor-agnostic embedding provider interface (DIP) for generating 768-dimension semantic vectors.
 */
public interface EmbeddingProviderStrategy {
    String providerKey();
    boolean isConfigured();
    int dimensions();
    float[] embed(String text);
}
