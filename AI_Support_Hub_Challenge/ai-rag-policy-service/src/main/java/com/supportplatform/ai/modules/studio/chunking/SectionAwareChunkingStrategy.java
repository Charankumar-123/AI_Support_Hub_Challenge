package com.supportplatform.ai.modules.studio.chunking;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default domain-agnostic section-aware chunker for POLICY_DOC, SOP, MARKDOWN, and URL content.
 * Splits by headings/sections while keeping lists and tables intact, applying sentence-boundary
 * overlap (~15%) when a section exceeds the target chunk window.
 */
@Component
@Order(100)
public class SectionAwareChunkingStrategy implements DocumentChunkingStrategy {

    private static final int TARGET_MAX_CHARS = 1000;
    private static final int OVERLAP_CHARS = 150;
    private static final Pattern HEADING_LINE = Pattern.compile("^#{1,6}\\s+(.+)$");

    @Override
    public boolean supports(String sourceType) {
        return true;
    }

    @Override
    public List<ChunkDraft> chunk(String documentTitle, String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            return List.of();
        }
        String normalized = rawContent.replace("\r\n", "\n").trim();
        String[] lines = normalized.split("\n");

        List<ChunkDraft> result = new ArrayList<>();
        String currentHeading = documentTitle;
        StringBuilder currentSection = new StringBuilder();

        for (String line : lines) {
            Matcher headingMatcher = HEADING_LINE.matcher(line.trim());
            if (headingMatcher.matches()) {
                flushSection(result, currentHeading, currentSection);
                currentHeading = headingMatcher.group(1).trim();
                currentSection.setLength(0);
                continue;
            }
            if (!currentSection.isEmpty()) {
                currentSection.append('\n');
            }
            currentSection.append(line);
        }
        flushSection(result, currentHeading, currentSection);

        return result.isEmpty() ? List.of(ChunkDraft.of(documentTitle, normalized)) : result;
    }

    private void flushSection(List<ChunkDraft> out, String heading, StringBuilder sectionBuf) {
        String text = sectionBuf.toString().trim();
        if (text.isEmpty()) {
            return;
        }
        if (text.length() <= TARGET_MAX_CHARS) {
            out.add(ChunkDraft.of(heading, text));
            return;
        }
        // Pack paragraphs greedily up to TARGET_MAX_CHARS so related list items stay together
        String[] paragraphs = text.split("\\n\\s*\\n");
        StringBuilder acc = new StringBuilder();
        for (String rawPara : paragraphs) {
            String para = rawPara.trim();
            if (para.isEmpty()) continue;

            if (para.length() > TARGET_MAX_CHARS) {
                if (!acc.isEmpty()) {
                    out.add(ChunkDraft.of(heading, acc.toString()));
                    acc.setLength(0);
                }
                out.addAll(sliceWithOverlap(heading, para, TARGET_MAX_CHARS, OVERLAP_CHARS));
                continue;
            }
            if (acc.length() + para.length() + 2 > TARGET_MAX_CHARS && !acc.isEmpty()) {
                out.add(ChunkDraft.of(heading, acc.toString()));
                acc.setLength(0);
            }
            if (!acc.isEmpty()) acc.append("\n\n");
            acc.append(para);
        }
        if (!acc.isEmpty()) {
            out.add(ChunkDraft.of(heading, acc.toString()));
        }
    }

    static List<ChunkDraft> sliceWithOverlap(String heading, String text, int maxChars, int overlapChars) {
        List<ChunkDraft> chunks = new ArrayList<>();
        int start = 0;
        int len = text.length();
        while (start < len) {
            int end = Math.min(len, start + maxChars);
            if (end < len) {
                int sentenceBreak = findLastSentenceBreak(text, start + maxChars / 2, end);
                if (sentenceBreak > start) {
                    end = sentenceBreak;
                }
            }
            String piece = text.substring(start, end).trim();
            if (!piece.isEmpty()) {
                chunks.add(ChunkDraft.of(heading, piece));
            }
            if (end >= len) break;
            start = Math.max(start + 1, end - overlapChars);
        }
        return chunks;
    }

    private static int findLastSentenceBreak(String text, int minIdx, int maxIdx) {
        for (int i = maxIdx - 1; i >= minIdx; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '?' || c == '!' || c == '\n') {
                return i + 1;
            }
        }
        return -1;
    }
}
