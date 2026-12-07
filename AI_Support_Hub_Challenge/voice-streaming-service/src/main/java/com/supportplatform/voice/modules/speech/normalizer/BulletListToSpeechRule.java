package com.supportplatform.voice.modules.speech.normalizer;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Converts bulleted or numbered list items into smooth spoken clauses separated by commas/periods.
 */
@Component
@Order(20)
public class BulletListToSpeechRule implements SpokenTextRule {

    private static final Pattern INLINE_STAR_BULLET = Pattern.compile("\\s+\\*\\s+");
    private static final Pattern LINE_BULLET = Pattern.compile("(?m)^\\s*(?:[-*•]|\\d+[.)])\\s+");

    @Override
    public String apply(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        // Handle inline "include: * Item A * Item B" patterns produced by LLMs
        String result = INLINE_STAR_BULLET.matcher(text).replaceAll(", ");
        // Handle multi-line bullet lists
        String[] lines = result.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String rawLine : lines) {
            String trimmed = LINE_BULLET.matcher(rawLine).replaceFirst("").trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                char prev = sb.charAt(sb.length() - 1);
                if (prev == ':' || prev == ',' || prev == ';' || prev == '.' || prev == '?' || prev == '!') {
                    sb.append(' ');
                } else {
                    sb.append(", ");
                }
            }
            sb.append(trimmed);
        }
        return sb.toString().replace(":,", ":");
    }
}
