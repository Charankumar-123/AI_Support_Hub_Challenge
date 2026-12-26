package com.supportplatform.ai.modules.orchestrator.service;

import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderStrategy;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Domain-agnostic conversational query rewriter.
 * Resolves vague or anaphoric follow-up questions (e.g., "Do you have any other thing?",
 * "What about that one?") into standalone search queries before RAG retrieval, with a strict
 * latency budget and deterministic context-merging fallback.
 */
@Slf4j
@Service
public class ConversationalQueryRewriter {

    private static final Set<String> ANAPHORIC_CUES = Set.of(
            "it", "that", "this", "they", "them", "those", "these", "one", "ones",
            "other", "another", "else", "more", "only", "also", "too", "same", "besides"
    );

    private final boolean enabled;
    private final long timeoutMs;
    private final ExecutorService rewriteExecutor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "rag-query-rewriter");
        t.setDaemon(true);
        return t;
    });

    public ConversationalQueryRewriter(
            @Value("${platform.rag.query-rewrite.enabled:true}") boolean enabled,
            @Value("${platform.rag.query-rewrite.timeout-ms:1500}") long timeoutMs) {
        this.enabled = enabled;
        this.timeoutMs = Math.max(300L, timeoutMs);
    }

    @PreDestroy
    public void shutdown() {
        rewriteExecutor.shutdownNow();
    }

    public String rewriteForRetrieval(
            String rawQuery,
            List<LlmChatMessage> history,
            LlmProviderStrategy strategy,
            String modelName) {
        return rewriteForRetrieval(rawQuery, history, strategy, modelName, "en");
    }

    public String rewriteForRetrieval(
            String rawQuery,
            List<LlmChatMessage> history,
            LlmProviderStrategy strategy,
            String modelName,
            String preferredLanguage) {
        if (!enabled || rawQuery == null || rawQuery.isBlank()) {
            return rawQuery == null ? "" : rawQuery.trim();
        }
        String trimmed = rawQuery.trim();
        boolean isNonEnglish = preferredLanguage != null && !preferredLanguage.isBlank()
                && !preferredLanguage.toLowerCase().startsWith("en")
                && !"auto".equalsIgnoreCase(preferredLanguage);

        boolean hasHistory = history != null && !history.isEmpty();
        if (!isNonEnglish && (!hasHistory || !needsRewrite(trimmed))) {
            return trimmed;
        }

        if (strategy != null && strategy.isConfigured()) {
            // Local Ollama runs requests sequentially on one model slot; avoid firing a separate
            // 1500ms pre-rewrite call that times out and clogs Ollama behind orphaned requests.
            if ("OLLAMA".equalsIgnoreCase(strategy.providerKey()) && timeoutMs < 4000L) {
                return hasHistory ? buildDeterministicContextQuery(trimmed, history) : trimmed;
            }
            CompletableFuture<LlmGenerationResult> future = null;
            try {
                List<LlmChatMessage> rewritePrompt = buildRewritePrompt(trimmed, hasHistory ? history : List.of(), isNonEnglish);
                future = CompletableFuture.supplyAsync(
                        () -> strategy.generate(modelName, rewritePrompt), rewriteExecutor);
                LlmGenerationResult result = future.get(timeoutMs, TimeUnit.MILLISECONDS);
                if (result != null && result.getContent() != null && !result.getContent().isBlank()) {
                    String cleaned = sanitizeRewrittenQuery(result.getContent());
                    if (!cleaned.isBlank() && cleaned.length() <= 180) {
                        log.debug("Rewrote query for RAG retrieval (lang={}, len {} -> {})",
                                preferredLanguage, trimmed.length(), cleaned.length());
                        return cleaned;
                    }
                }
            } catch (Exception ex) {
                if (future != null) {
                    future.cancel(true);
                }
                log.debug("Query rewrite timed out or skipped ({}); using deterministic context merge", ex.getClass().getSimpleName());
            }
        }
        return hasHistory ? buildDeterministicContextQuery(trimmed, history) : trimmed;
    }

    protected boolean needsRewrite(String query) {
        String lower = query.toLowerCase().replaceAll("[^\\p{L}\\p{M}\\p{N}\\s]", " ").trim();
        if (lower.isEmpty()) {
            return false;
        }
        String[] words = lower.split("\\s+");
        if (words.length > 10) {
            return false;
        }
        if (lower.contains("what about") || lower.contains("how about") || lower.contains("any other")
                || lower.contains("anything else") || lower.contains("tell me more")) {
            return true;
        }
        for (String word : words) {
            if (ANAPHORIC_CUES.contains(word)) {
                return true;
            }
        }
        return false;
    }

    protected String buildDeterministicContextQuery(String rawQuery, List<LlmChatMessage> history) {
        String previousUser = "";
        for (int i = history.size() - 1; i >= 0; i--) {
            LlmChatMessage msg = history.get(i);
            if ("user".equalsIgnoreCase(msg.getRole()) && msg.getContent() != null && !msg.getContent().isBlank()) {
                previousUser = msg.getContent().trim();
                break;
            }
        }
        if (previousUser.isEmpty()) {
            return rawQuery;
        }
        String combined = previousUser + " " + rawQuery;
        return combined.length() > 200 ? combined.substring(0, 200) : combined;
    }

    private List<LlmChatMessage> buildRewritePrompt(String rawQuery, List<LlmChatMessage> history, boolean translateToEnglish) {
        StringBuilder recent = new StringBuilder();
        int start = Math.max(0, history.size() - 3);
        for (int i = start; i < history.size(); i++) {
            LlmChatMessage m = history.get(i);
            if (m.getContent() != null && !m.getContent().isBlank()) {
                recent.append(m.getRole()).append(": ").append(m.getContent().trim()).append("\n");
            }
        }
        String systemInstruction = translateToEnglish
                ? "Translate and rewrite the user's latest voice message into a single self-contained English search query (under 15 words) using the conversation context. Account for minor speech-to-text phonetic errors or phonetically spelled loanwords. Output ONLY the clean English search query with no quotes or explanation."
                : "Rewrite the user's latest follow-up message into a single self-contained search query (under 15 words) using the conversation context. Account for minor speech-to-text typos. Output ONLY the rewritten query text with no quotes or explanation.";
        return List.of(
                LlmChatMessage.builder().role("system").content(systemInstruction).build(),
                LlmChatMessage.builder()
                        .role("user")
                        .content((recent.isEmpty() ? "" : "Recent conversation:\n" + recent + "\n") + "Latest message: " + rawQuery)
                        .build()
        );
    }

    private String sanitizeRewrittenQuery(String content) {
        String firstLine = content.split("\\r?\\n")[0].trim();
        return firstLine.replaceAll("^[\"']+|[\"']+$", "").trim();
    }
}
