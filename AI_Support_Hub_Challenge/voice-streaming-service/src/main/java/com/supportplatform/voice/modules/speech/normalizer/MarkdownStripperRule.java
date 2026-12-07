package com.supportplatform.voice.modules.speech.normalizer;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Removes markdown syntax, inline code ticks, markdown links, and internal RAG source prefixes
 * so TTS engines never speak formatting artifacts like "asterisk" or raw brackets.
 */
@Component
@Order(10)
public class MarkdownStripperRule implements SpokenTextRule {

    private static final Pattern SOURCE_PREFIX = Pattern.compile("^\\[[^\\]]+\\]\\s*");
    private static final Pattern CONTROL_SIGNALS = Pattern.compile(
            "\\[(?:END_CALL|CREATE_TICKET|ESCALATE_HUMAN|SENTIMENT:[A-Z]+|FOLLOW_UP_REQUIRED|NO_FOLLOW_UP)]",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LLM_SPECIAL_TOKENS = Pattern.compile("<(?:bos|eos|pad|unk|/?s|\\|[^|]+\\|)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[([^\\]]+)]\\([^)]+\\)");
    private static final Pattern HEADING_PREFIX = Pattern.compile("(?m)^#{1,6}\\s+");
    private static final Pattern EMPHASIS = Pattern.compile("(\\*\\*|__|~~|`)");

    @Override
    public String apply(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String result = SOURCE_PREFIX.matcher(text).replaceFirst("");
        result = CONTROL_SIGNALS.matcher(result).replaceAll("");
        result = LLM_SPECIAL_TOKENS.matcher(result).replaceAll("");
        result = MARKDOWN_LINK.matcher(result).replaceAll("$1");
        result = HEADING_PREFIX.matcher(result).replaceAll("");
        result = EMPHASIS.matcher(result).replaceAll("");
        // Strip isolated inline emphasis asterisks like *word* without touching space-delimited inline bullets (* item)
        result = result.replaceAll("(?<!\\S)\\*(?!\\s)([^\\n*]+?)(?<!\\s)\\*(?!\\S)", "$1");
        return result;
    }
}
