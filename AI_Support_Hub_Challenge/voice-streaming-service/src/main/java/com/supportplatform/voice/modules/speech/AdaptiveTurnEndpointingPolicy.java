package com.supportplatform.voice.modules.speech;

import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Domain-agnostic adaptive turn-taking policy:
 * - Immediate commit (0ms extra wait) for short confirmations/closings and terminal punctuation.
 * - Patient window (1200ms) when the caller pauses on a hesitation ("um", "uh") or connector ("and", "because").
 * - Short grace window (300ms) for ambiguous trailing fragments without terminal punctuation.
 */
@Component
public class AdaptiveTurnEndpointingPolicy implements TurnEndpointingPolicy {

    private static final long IMMEDIATE_MS = 0L;
    private static final long BRIEF_GRACE_MS = 300L;
    private static final long PATIENT_CONTINUATION_MS = 1200L;

    private static final Set<String> QUICK_COMPLETE_UTTERANCES = Set.of(
            "yes", "yeah", "yep", "no", "nope", "okay", "ok", "sure", "thanks", "thank you",
            "alright", "got it", "bye", "goodbye", "hello", "hi", "hey", "no thanks", "okay thanks"
    );

    private static final Set<String> HESITATION_AND_CONNECTORS = Set.of(
            "um", "uh", "erm", "hmm", "like", "actually", "basically",
            "from", "to", "for", "and", "or", "but", "with", "at", "on", "in",
            "my", "the", "a", "an", "of", "about", "because", "so", "if", "that", "need", "want"
    );

    @Override
    public long computeDeferredFlushDelayMs(String accumulatedUtterance) {
        if (accumulatedUtterance == null || accumulatedUtterance.isBlank()) {
            return IMMEDIATE_MS;
        }
        String trimmed = accumulatedUtterance.trim();
        String lowerAlpha = trimmed.toLowerCase().replaceAll("[^\\p{L}\\p{M}\\s]", " ").replaceAll("\\s+", " ").trim();
        if (lowerAlpha.isEmpty()) {
            return IMMEDIATE_MS;
        }
        if (QUICK_COMPLETE_UTTERANCES.contains(lowerAlpha)) {
            return IMMEDIATE_MS;
        }

        String[] words = lowerAlpha.split("\\s+");
        String lastWord = words[words.length - 1];
        if (HESITATION_AND_CONNECTORS.contains(lastWord)) {
            return PATIENT_CONTINUATION_MS;
        }

        char lastChar = trimmed.charAt(trimmed.length() - 1);
        if (lastChar == '?' || lastChar == '.' || lastChar == '!') {
            return IMMEDIATE_MS;
        }
        return words.length <= 2 ? BRIEF_GRACE_MS : IMMEDIATE_MS;
    }
}
