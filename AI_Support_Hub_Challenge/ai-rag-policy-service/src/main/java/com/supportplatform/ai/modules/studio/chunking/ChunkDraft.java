package com.supportplatform.ai.modules.studio.chunking;

/**
 * Immutable draft representing a semantically coherent knowledge chunk ready for persistence and embedding.
 */
public record ChunkDraft(
        String sectionHeading,
        String content,
        int estimatedTokens
) {
    public static ChunkDraft of(String sectionHeading, String content) {
        String cleanContent = content == null ? "" : content.trim();
        String cleanHeading = (sectionHeading != null && !sectionHeading.isBlank())
                ? sectionHeading.trim().substring(0, Math.min(sectionHeading.trim().length(), 255))
                : null;
        int tokens = cleanContent.isEmpty() ? 1 : Math.max(1, cleanContent.split("\\s+").length);
        return new ChunkDraft(cleanHeading, cleanContent, tokens);
    }
}
