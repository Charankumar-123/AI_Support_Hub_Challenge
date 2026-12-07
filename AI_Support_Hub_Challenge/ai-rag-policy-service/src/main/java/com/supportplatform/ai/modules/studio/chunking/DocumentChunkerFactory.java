package com.supportplatform.ai.modules.studio.chunking;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Factory selecting the optimal DocumentChunkingStrategy for a given document sourceType.
 */
@Component
public class DocumentChunkerFactory {

    private final List<DocumentChunkingStrategy> strategies;

    public DocumentChunkerFactory(List<DocumentChunkingStrategy> strategies) {
        this.strategies = strategies != null ? List.copyOf(strategies) : List.of();
    }

    public List<ChunkDraft> chunkDocument(String sourceType, String title, String content) {
        for (DocumentChunkingStrategy strategy : strategies) {
            if (strategy.supports(sourceType)) {
                return strategy.chunk(title, content);
            }
        }
        return new SectionAwareChunkingStrategy().chunk(title, content);
    }
}
