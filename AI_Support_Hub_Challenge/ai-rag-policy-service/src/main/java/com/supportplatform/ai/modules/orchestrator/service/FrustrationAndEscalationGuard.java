package com.supportplatform.ai.modules.orchestrator.service;

import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Domain-agnostic frustration and repeated-miss detector.
 * Identifies caller dissatisfaction, repeated unanswered questions, or consecutive low-confidence
 * turns and recommends empathetic de-escalation + warm human specialist handoff.
 */
@Service
public class FrustrationAndEscalationGuard {

    public record EscalationAssessment(
            boolean frustrated,
            boolean recommendHumanHandoff,
            String promptGuidance
    ) {
        public static EscalationAssessment none() {
            return new EscalationAssessment(false, false, null);
        }
    }

    public EscalationAssessment assess(String customerMessage, List<LlmChatMessage> history, List<String> ragChunks) {
        if (customerMessage == null || customerMessage.isBlank()) {
            return EscalationAssessment.none();
        }
        String lower = customerMessage.toLowerCase();

        boolean explicitFrustration = lower.contains("not the answer")
                || lower.contains("not what i asked")
                || lower.contains("you're not listening")
                || lower.contains("not listening")
                || lower.contains("already told you")
                || lower.contains("already asked")
                || lower.contains("wrong answer")
                || lower.contains("stop repeating")
                || lower.contains("useless")
                || lower.contains("frustrated")
                || lower.contains("terrible");

        boolean repeatedQuestion = isRepeatingPreviousUserQuestion(lower, history);
        boolean consecutiveLowConfidence = (ragChunks == null || ragChunks.isEmpty())
                && previousAssistantApologizedOrMissed(history);

        if (explicitFrustration || (repeatedQuestion && (ragChunks == null || ragChunks.isEmpty()))) {
            return new EscalationAssessment(
                    true,
                    true,
                    "The caller appears frustrated or feels unheard. Apologize briefly and warmly, directly address their concern if possible, and proactively offer to connect them with a human specialist right away."
            );
        }
        if (consecutiveLowConfidence) {
            return new EscalationAssessment(
                    false,
                    true,
                    "No verified facts matched across consecutive turns. Be transparent that you don't have that exact detail on file and offer a warm handoff to a human specialist."
            );
        }
        return EscalationAssessment.none();
    }

    /**
     * Domain-agnostic handoff confirmation detector:
     * Returns true when the previous assistant turn offered to connect the caller to a team/specialist
     * or create a ticket, and the caller replies affirmatively ("yes", "sure", "proceed", "go ahead").
     */
    public boolean isConfirmingHandoffOffer(String customerMessage, List<LlmChatMessage> history) {
        if (customerMessage == null || customerMessage.isBlank() || history == null || history.isEmpty()) {
            return false;
        }
        String rawLower = customerMessage.trim().toLowerCase();
        String cleaned = rawLower.replaceAll("[^\\p{L}\\p{M}\\s]", " ").replaceAll("\\s+", " ").trim();
        String[] rawWords = rawLower.split("\\s+");
        if (rawWords.length == 0 || rawWords.length > 8) {
            return false;
        }
        boolean englishAffirmative = cleaned.contains("yes")
                || cleaned.contains("yeah")
                || cleaned.contains("yep")
                || cleaned.contains("sure")
                || cleaned.contains("proceed")
                || cleaned.contains("go ahead")
                || cleaned.contains("please do")
                || cleaned.contains("connect me")
                || cleaned.equals("ok")
                || cleaned.equals("okay")
                || cleaned.equals("please");
        boolean indicAffirmative = rawLower.contains("சரி")
                || rawLower.contains("பண்ணுங்க")
                || rawLower.contains("செய்யுங்க")
                || rawLower.contains("ஆமா")
                || rawLower.contains("ஆம்")
                || rawLower.contains("हाँ")
                || rawLower.contains("ठीक")
                || rawLower.contains("कर दीजिए")
                || rawLower.contains("అవును")
                || rawLower.contains("సరే")
                || rawLower.contains("ಹೌದು")
                || rawLower.contains("ಸರಿ")
                || rawLower.contains("അതെ")
                || rawLower.contains("ശരി")
                || rawLower.contains("হ্যাঁ")
                || rawLower.contains("હા");
        boolean affirmative = englishAffirmative || indicAffirmative;
        if (!affirmative || cleaned.contains("no ") || cleaned.startsWith("no") || cleaned.contains("not ")
                || rawLower.contains("வேண்டாம்") || rawLower.contains("नहीं")) {
            return false;
        }

        for (int i = history.size() - 1; i >= 0; i--) {
            LlmChatMessage msg = history.get(i);
            if ("assistant".equalsIgnoreCase(msg.getRole()) && msg.getContent() != null) {
                String prev = msg.getContent().toLowerCase();
                return prev.contains("connect you")
                        || prev.contains("transfer you")
                        || prev.contains("specialist")
                        || prev.contains("support team")
                        || prev.contains("our team")
                        || prev.contains("human")
                        || prev.contains("ticket")
                        || prev.contains("follow up")
                        || prev.contains("டிக்கெட்")
                        || prev.contains("குழுவினர்")
                        || prev.contains("टिकट")
                        || prev.contains("टीम")
                        || prev.contains("టికెట్")
                        || prev.contains("ಟಿಕೆಟ್")
                        || prev.contains("ടിക്കറ്റ്");
            }
        }
        return false;
    }

    private boolean isRepeatingPreviousUserQuestion(String currentLower, List<LlmChatMessage> history) {
        if (history == null || history.isEmpty()) {
            return false;
        }
        Set<String> currentTokens = contentTokens(currentLower);
        if (currentTokens.size() < 3) {
            return false;
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            LlmChatMessage msg = history.get(i);
            if ("user".equalsIgnoreCase(msg.getRole()) && msg.getContent() != null) {
                Set<String> prevTokens = contentTokens(msg.getContent().toLowerCase());
                if (prevTokens.isEmpty()) return false;
                long overlap = currentTokens.stream().filter(prevTokens::contains).count();
                double jaccard = (double) overlap / Math.max(1, (currentTokens.size() + prevTokens.size() - overlap));
                return jaccard >= 0.65;
            }
        }
        return false;
    }

    private boolean previousAssistantApologizedOrMissed(List<LlmChatMessage> history) {
        if (history == null || history.isEmpty()) {
            return false;
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            LlmChatMessage msg = history.get(i);
            if ("assistant".equalsIgnoreCase(msg.getRole()) && msg.getContent() != null) {
                String lower = msg.getContent().toLowerCase();
                return lower.contains("apologize")
                        || lower.contains("don't have that")
                        || lower.contains("do not have that")
                        || lower.contains("couldn't catch")
                        || lower.contains("repeat your request");
            }
        }
        return false;
    }

    private Set<String> contentTokens(String text) {
        return Arrays.stream(text.split("[^\\p{L}\\p{M}\\p{N}]+"))
                .filter(t -> t.length() >= 3)
                .collect(Collectors.toSet());
    }
}
