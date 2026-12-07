package com.supportplatform.ai.modules.studio.chunking;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * FAQ-specialized chunker that keeps each Question + Answer pair intact in a single retrievable unit.
 * Supports "Q: ... A: ...", Markdown headings ending in "?", and blank-line Q&A blocks.
 */
@Component
@Order(10)
public class FaqPairChunkingStrategy implements DocumentChunkingStrategy {

    private static final int MAX_FAQ_CHUNK_CHARS = 1000;
    private static final Pattern QA_SPLIT = Pattern.compile("(?m)(?=^(?:Q\\d*\\s*[:.)]|#{1,4}\\s+.*\\?))");
    private static final Pattern QUESTION_LINE = Pattern.compile("^(?:Q\\d*\\s*[:.)]|#{1,4})\\s*(.+)$");

    @Override
    public boolean supports(String sourceType) {
        return "FAQ".equalsIgnoreCase(sourceType);
    }

    @Override
    public List<ChunkDraft> chunk(String documentTitle, String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            return List.of();
        }
        String normalized = rawContent.replace("\r\n", "\n").trim();
        String[] blocks = QA_SPLIT.split(normalized);
        List<ChunkDraft> drafts = new ArrayList<>();

        for (String rawBlock : blocks) {
            String block = rawBlock.trim();
            if (block.isEmpty()) {
                continue;
            }
            String firstLine = block.split("\n", 2)[0].trim();
            String heading = documentTitle;
            Matcher m = QUESTION_LINE.matcher(firstLine);
            if (m.matches()) {
                heading = m.group(1).trim();
            } else if (firstLine.endsWith("?") && firstLine.length() <= 180) {
                heading = firstLine;
            }

            if (block.length() <= MAX_FAQ_CHUNK_CHARS) {
                drafts.add(ChunkDraft.of(heading, block));
            } else {
                drafts.addAll(SectionAwareChunkingStrategy.sliceWithOverlap(heading, block, MAX_FAQ_CHUNK_CHARS, 150));
            }
        }
        return drafts.isEmpty() ? List.of(ChunkDraft.of(documentTitle, normalized)) : drafts;
    }
}
