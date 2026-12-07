package com.supportplatform.ai.modules.orchestrator.rag;

import java.util.UUID;

/**
 * Ranked knowledge chunk candidate emitted by semantic (pgvector) or full-text (tsvector) retrieval.
 */
public record RankedChunk(
        UUID chunkId,
        String formattedContent,
        double score
) {}
