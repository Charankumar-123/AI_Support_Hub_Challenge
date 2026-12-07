package com.supportplatform.ai.modules.orchestrator.embedding;

import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinates vendor-agnostic embedding generation with a bounded LRU cache for repeated queries
 * and formats float arrays into PostgreSQL pgvector literals.
 */
@Service
public class EmbeddingService {

    private static final int MAX_QUERY_CACHE = 256;

    private final List<EmbeddingProviderStrategy> strategies;
    private final Map<String, float[]> queryCache = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_QUERY_CACHE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, float[]> eldest) {
                    return size() > MAX_QUERY_CACHE;
                }
            });

    public EmbeddingService(List<EmbeddingProviderStrategy> strategies) {
        this.strategies = strategies != null ? List.copyOf(strategies) : List.of();
    }

    public float[] embedQuery(String query) {
        if (query == null || query.isBlank()) {
            return new float[0];
        }
        String key = query.trim().toLowerCase();
        float[] cached = queryCache.get(key);
        if (cached != null) {
            return cached;
        }
        float[] computed = embedDocumentText(query);
        if (computed.length > 0) {
            queryCache.put(key, computed);
        }
        return computed;
    }

    public float[] embedDocumentText(String text) {
        if (text == null || text.isBlank()) {
            return new float[0];
        }
        for (EmbeddingProviderStrategy strategy : strategies) {
            if (!strategy.isConfigured()) {
                continue;
            }
            float[] vec = strategy.embed(text);
            if (vec != null && vec.length > 0) {
                return vec;
            }
        }
        return new float[0];
    }

    public String toPgVectorLiteral(float[] vector) {
        if (vector == null || vector.length == 0) {
            return null;
        }
        StringBuilder sb = new StringBuilder(vector.length * 10);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vector[i]);
        }
        sb.append(']');
        return sb.toString();
    }
}
