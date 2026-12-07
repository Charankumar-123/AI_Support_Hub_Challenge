package com.supportplatform.ai.modules.studio.chunking;

import java.util.List;

/**
 * Strategy interface for splitting tenant knowledge documents into coherent, high-recall chunks.
 */
public interface DocumentChunkingStrategy {
    boolean supports(String sourceType);
    List<ChunkDraft> chunk(String documentTitle, String rawContent);
}
