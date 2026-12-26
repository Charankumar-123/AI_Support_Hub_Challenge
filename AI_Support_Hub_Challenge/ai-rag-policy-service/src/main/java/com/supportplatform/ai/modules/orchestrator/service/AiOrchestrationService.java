package com.supportplatform.ai.modules.orchestrator.service;

import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.ExecutedToolCallDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnRequestDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnResponseDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.RagSourceDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.SummarizeConversationRequestDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.SummarizeConversationResponseDto;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.tools.StructuredToolPlanner;
import com.supportplatform.ai.modules.orchestrator.tools.ToolPlanOutcome;
import com.supportplatform.ai.modules.platformllm.service.PlatformLlmSettingsService;
import com.supportplatform.ai.modules.studio.entity.AiAgentEntity;
import com.supportplatform.ai.modules.studio.entity.AiConfigVersionEntity;
import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;
import com.supportplatform.ai.modules.studio.entity.ToolExecutionEntity;
import com.supportplatform.ai.modules.studio.repository.AiAgentRepository;
import com.supportplatform.ai.modules.studio.repository.AiConfigVersionRepository;
import com.supportplatform.ai.modules.studio.repository.OrganizationToolRepository;
import com.supportplatform.ai.modules.studio.repository.ToolExecutionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Live AI Turn Orchestrator & Conversation Summarizer.
 * Combines Tenant RAG + Active System Instructions + Risk-Gated Tool Evaluation + Ollama/OpenAI Strategy.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiOrchestrationService {

    private final AiAgentRepository agentRepository;
    private final AiConfigVersionRepository configVersionRepository;
    private final OrganizationToolRepository toolRepository;
    private final ToolExecutionRepository toolExecutionRepository;
    private final TenantRagRetrievalService ragRetrievalService;
    private final PlatformLlmSettingsService platformLlmSettingsService;
    private final PromptAssemblyService promptAssemblyService;
    private final ConversationalQueryRewriter queryRewriter;
    private final FrustrationAndEscalationGuard frustrationGuard;
    private final StructuredToolPlanner structuredToolPlanner;
    private final LanguageDetectorService languageDetectorService;

    // 30-second per-tenant cache for active AI Agent + Config + Enabled Tools (eliminates DB latency on voice turns)
    private final Map<String, CachedTenantAiContext> tenantContextCache = new ConcurrentHashMap<>();

    private record CachedTenantAiContext(
            AiAgentEntity agent,
            AiConfigVersionEntity activeConfig,
            List<OrganizationToolEntity> enabledTools,
            long expiresAtMs
    ) {}

    public void evictTenantCache(String tenantSchema) {
        if (tenantSchema != null) {
            tenantContextCache.remove(tenantSchema);
        }
    }

    private CachedTenantAiContext loadCachedTenantContext(String tenantSchema) {
        long now = System.currentTimeMillis();
        CachedTenantAiContext cached = tenantContextCache.get(tenantSchema);
        if (cached != null && cached.expiresAtMs() > now) {
            return cached;
        }
        AiAgentEntity agent = agentRepository.findAllByOrderByCreatedAtAsc().stream().findFirst().orElse(null);
        AiConfigVersionEntity activeConfig = null;
        if (agent != null) {
            activeConfig = configVersionRepository
                    .findByAiAgentIdAndVersionNumber(agent.getId(), agent.getActiveVersionNumber())
                    .orElseGet(() -> configVersionRepository
                            .findTopByAiAgentIdOrderByVersionNumberDesc(agent.getId()).orElse(null));
        }
        List<OrganizationToolEntity> enabledTools = toolRepository.findAllByOrderByCategoryAscToolNameAsc()
                .stream().filter(t -> Boolean.TRUE.equals(t.getIsEnabled())).toList();
        CachedTenantAiContext fresh = new CachedTenantAiContext(agent, activeConfig, enabledTools, now + 30_000L);
        tenantContextCache.put(tenantSchema, fresh);
        return fresh;
    }

    /**
     * Real-Time Streaming Voice Orchestrator:
     * Streams LLM tokens, detects completed sentences immediately, invokes onSentence(sentence),
     * and returns the complete OrchestrateTurnResponseDto for async persistence.
     */
    @Transactional(readOnly = true)
    public OrchestrateTurnResponseDto orchestrateTurnStream(
            String tenantSchema, OrchestrateTurnRequestDto req, Consumer<String> onSentence) {
        String message = req.getCustomerMessage().trim();
        String lower = message.toLowerCase();

        CachedTenantAiContext ctx = loadCachedTenantContext(tenantSchema);
        LlmProviderStrategy strategy = platformLlmSettingsService.resolveActiveStrategy();
        String activeModel = platformLlmSettingsService.getActiveSelection().modelName();

        String effectiveLang = languageDetectorService.resolveEffectiveLanguage(
                req.getPreferredLanguage(), message, ctx.agent() != null ? ctx.agent().getDefaultLanguage() : "en");
        if (languageDetectorService.isNonEnglish(effectiveLang)) {
            req.setPreferredLanguage(languageDetectorService.displayNameFor(effectiveLang));
        }
        String retrievalQuery = queryRewriter.rewriteForRetrieval(message, req.getHistory(), strategy, activeModel, effectiveLang);
        RagRetrievalOutcome retrieval = retrieveSourcesAndChunks(retrievalQuery, 4);
        List<String> ragChunks = retrieval.chunks();
        List<RagSourceDto> sourcesUsed = retrieval.sources();

        FrustrationAndEscalationGuard.EscalationAssessment escalation =
                frustrationGuard.assess(message, req.getHistory(), ragChunks);
        String sentiment = escalation.frustrated() ? "NEGATIVE" : detectSentiment(lower);
        boolean humanRequested = frustrationGuard.isConfirmingHandoffOffer(message, req.getHistory())
                || isExplicitHumanRequest(lower);
        String toolPlanQuery = (retrievalQuery != null && !retrievalQuery.isBlank()) ? retrievalQuery : message;
        ToolPlanOutcome toolPlan = structuredToolPlanner.plan(toolPlanQuery, req.getHistory(), ctx.enabledTools());
        Optional<OrganizationToolEntity> matchedTool = toolPlan.decision() == ToolPlanOutcome.Decision.EXECUTE
                ? Optional.ofNullable(toolPlan.tool())
                : Optional.empty();

        ExecutedToolCallDto executedToolCall = null;
        boolean actionTriggered = false;
        boolean requiresApproval = false;
        String recommendedPriority = "MEDIUM";

        if (matchedTool.isPresent()) {
            OrganizationToolEntity tool = matchedTool.get();
            actionTriggered = true;
            boolean isHighRisk = "HIGH".equalsIgnoreCase(tool.getRiskLevel());
            requiresApproval = isHighRisk;
            recommendedPriority = isHighRisk ? "URGENT" : "HIGH";
            executedToolCall = ExecutedToolCallDto.builder()
                    .toolName(tool.getToolName())
                    .riskLevel(tool.getRiskLevel())
                    .status(isHighRisk ? "PENDING_APPROVAL" : "SUCCEEDED")
                    .sanitizedInput("{\"channel\":\"" + safe(req.getChannel(), "WEB_VOICE_CHAT") + "\"}")
                    .verifiedOutput(isHighRisk ? "{\"status\":\"PENDING_SUPERVISOR_APPROVAL\"}" : "{\"status\":\"EXECUTED\"}")
                    .latencyMs(35)
                    .build();
        } else if (humanRequested || escalation.recommendHumanHandoff()) {
            recommendedPriority = "HIGH";
        }

        List<LlmChatMessage> promptMessages = promptAssemblyService.buildPromptMessages(
                ctx.agent(), ctx.activeConfig(), ragChunks, executedToolCall, humanRequested, req,
                escalation.promptGuidance(), toolPlan.slotFollowUpPrompt());

        StringBuilder sentenceBuffer = new StringBuilder();
        Consumer<String> tokenConsumer = token -> {
            sentenceBuffer.append(token);
            String current = sentenceBuffer.toString();
            int boundary = findSentenceBoundary(current);
            if (boundary > 0) {
                String completed = stripControlSignals(current.substring(0, boundary));
                sentenceBuffer.delete(0, boundary);
                if (!completed.isEmpty()) {
                    onSentence.accept(completed);
                }
            }
        };

        LlmGenerationResult llmResult = strategy.generateStream(activeModel, promptMessages, tokenConsumer);

        // Automatic runtime failover to another configured provider if primary cloud LLM fails
        if (llmResult.getContent() == null || llmResult.getContent().isBlank()) {
            var failoverOpt = platformLlmSettingsService.resolveFailoverStrategy(strategy.providerKey());
            if (failoverOpt.isPresent()) {
                LlmProviderStrategy failover = failoverOpt.get();
                log.info("Primary LLM {} unavailable; failing over stream to {} ({})",
                        strategy.providerKey(), failover.providerKey(), failover.defaultModel());
                sentenceBuffer.setLength(0);
                llmResult = failover.generateStream(failover.defaultModel(), promptMessages, tokenConsumer);
            }
        }

        String rawContent = llmResult.getContent() != null ? llmResult.getContent() : "";
        boolean shouldEndCall = rawContent.contains("[END_CALL]") || isExplicitEndCallRequest(lower);
        if (rawContent.contains("[CREATE_TICKET]") || rawContent.contains("[ESCALATE_HUMAN]")) {
            humanRequested = true;
            recommendedPriority = "HIGH";
        }
        sentiment = resolveSentimentFromSignals(rawContent, sentiment);
        String detectedIntent = detectIntent(executedToolCall, humanRequested, shouldEndCall);

        String remainder = stripControlSignals(sentenceBuffer.toString());
        String replyText;
        if (!rawContent.isBlank()) {
            if (!remainder.isEmpty()) {
                onSentence.accept(remainder);
            }
            replyText = stripControlSignals(rawContent);
        } else {
            replyText = buildDeterministicFallbackReply(ctx.agent(), lower, ragChunks, executedToolCall, humanRequested, detectedIntent, toolPlan);
            onSentence.accept(replyText);
        }

        String resolutionType = (humanRequested || requiresApproval)
                ? "ESCALATED_TO_HUMAN"
                : (actionTriggered ? "ACTION_COMPLETED" : "RESOLVED_BY_AI");

        ConfidenceEvaluation confEval = evaluateConfidence(
                lower, ctx.activeConfig(), sourcesUsed, executedToolCall, req.getVerifiedExternalContext(), toolPlan);

        return OrchestrateTurnResponseDto.builder()
                .replyText(replyText)
                .providerUsed(llmResult.getProviderUsed())
                .modelUsed(llmResult.getModelUsed())
                .llmFallbackUsed(llmResult.isFallbackUsed())
                .detectedIntent(detectedIntent)
                .sentiment(sentiment)
                .actionTriggered(actionTriggered)
                .requiresHumanInvolvement(humanRequested || requiresApproval || escalation.recommendHumanHandoff())
                .requiresSupervisorApproval(requiresApproval)
                .shouldEndCall(shouldEndCall)
                .recommendedTicketPriority(recommendedPriority)
                .recommendedResolutionType(resolutionType)
                .rollingSummary(buildRollingSummary(req.getCustomerName(), detectedIntent, executedToolCall, humanRequested, message))
                .resolvedLanguage(effectiveLang)
                .ragChunkSnippets(ragChunks)
                .sourcesUsed(sourcesUsed)
                .confidenceScore(confEval.score())
                .lowConfidence(confEval.lowConfidence())
                .clarificationNeeded(confEval.clarificationNeeded())
                .executedToolCall(executedToolCall)
                .build();
    }

    private static final java.util.regex.Pattern CONTROL_SIGNAL_PATTERN = java.util.regex.Pattern.compile(
            "\\[(?:END_CALL|CREATE_TICKET|ESCALATE_HUMAN|SENTIMENT:(?:POSITIVE|NEGATIVE|NEUTRAL)|FOLLOW_UP_REQUIRED|NO_FOLLOW_UP)]",
            java.util.regex.Pattern.CASE_INSENSITIVE
    );

    private String stripControlSignals(String text) {
        if (text == null) return "";
        return CONTROL_SIGNAL_PATTERN.matcher(text)
                .replaceAll("")
                .replaceAll("\\s{2,}", " ")
                .trim();
    }

    private String resolveSentimentFromSignals(String rawContent, String fallbackSentiment) {
        if (rawContent == null) return fallbackSentiment;
        if (rawContent.contains("[SENTIMENT:NEGATIVE]")) return "NEGATIVE";
        if (rawContent.contains("[SENTIMENT:POSITIVE]")) return "POSITIVE";
        if (rawContent.contains("[SENTIMENT:NEUTRAL]")) return "NEUTRAL";
        return fallbackSentiment;
    }

    private boolean isExplicitHumanRequest(String lower) {
        return lower.contains("human") || lower.contains("agent") || lower.contains("manager")
                || lower.contains("supervisor") || lower.contains("escalate");
    }

    private int findSentenceBoundary(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == '.' || c == '?' || c == '!') && i >= 12) {
                if (i + 1 == text.length() || Character.isWhitespace(text.charAt(i + 1))) {
                    return i + 1;
                }
            }
        }
        return -1;
    }

    @Transactional
    public OrchestrateTurnResponseDto orchestrateTurn(OrchestrateTurnRequestDto req) {
        String message = req.getCustomerMessage().trim();
        String lower = message.toLowerCase();

        // 1. Load active tenant AI agent & versioned system instructions
        AiAgentEntity agent = agentRepository.findAllByOrderByCreatedAtAsc().stream().findFirst().orElse(null);
        AiConfigVersionEntity activeConfig = null;
        if (agent != null) {
            activeConfig = configVersionRepository
                    .findByAiAgentIdAndVersionNumber(agent.getId(), agent.getActiveVersionNumber())
                    .orElseGet(() -> configVersionRepository
                            .findTopByAiAgentIdOrderByVersionNumberDesc(agent.getId()).orElse(null));
        }

        // 2. Resolve active LLM + rewrite vague follow-up queries before top-4 PUBLIC_CUSTOMER RAG retrieval
        LlmProviderStrategy strategy = platformLlmSettingsService.resolveActiveStrategy();
        String activeModel = platformLlmSettingsService.getActiveSelection().modelName();
        String effectiveLang = languageDetectorService.resolveEffectiveLanguage(
                req.getPreferredLanguage(), message, agent != null ? agent.getDefaultLanguage() : "en");
        if (languageDetectorService.isNonEnglish(effectiveLang)) {
            req.setPreferredLanguage(languageDetectorService.displayNameFor(effectiveLang));
        }
        String retrievalQuery = queryRewriter.rewriteForRetrieval(message, req.getHistory(), strategy, activeModel, effectiveLang);
        RagRetrievalOutcome retrieval = retrieveSourcesAndChunks(retrievalQuery, 4);
        List<String> ragChunks = retrieval.chunks();
        List<RagSourceDto> sourcesUsed = retrieval.sources();

        // 3. Evaluate frustration/escalation, sentiment, and schema-driven tool planning
        FrustrationAndEscalationGuard.EscalationAssessment escalation =
                frustrationGuard.assess(message, req.getHistory(), ragChunks);
        String sentiment = escalation.frustrated() ? "NEGATIVE" : detectSentiment(lower);
        boolean humanRequested = frustrationGuard.isConfirmingHandoffOffer(message, req.getHistory())
                || isExplicitHumanRequest(lower);

        List<OrganizationToolEntity> enabledTools = toolRepository.findAllByOrderByCategoryAscToolNameAsc()
                .stream().filter(t -> Boolean.TRUE.equals(t.getIsEnabled())).toList();

        ExecutedToolCallDto executedToolCall = null;
        boolean actionTriggered = false;
        boolean requiresApproval = false;
        String recommendedPriority = "MEDIUM";
        ToolPlanOutcome toolPlan = ToolPlanOutcome.none();

        if (req.getPreExecutedToolCall() != null && req.getPreExecutedToolCall().getToolName() != null) {
            executedToolCall = req.getPreExecutedToolCall();
            actionTriggered = true;
            if (req.getConversationId() != null) {
                toolExecutionRepository.save(ToolExecutionEntity.builder()
                        .id(UUID.randomUUID())
                        .conversationId(req.getConversationId())
                        .toolName(executedToolCall.getToolName())
                        .idempotencyKey("tool_exec:" + req.getConversationId() + ":" + UUID.randomUUID())
                        .status(safe(executedToolCall.getStatus(), "SUCCEEDED"))
                        .sanitizedInput(executedToolCall.getSanitizedInput())
                        .verifiedOutput(executedToolCall.getVerifiedOutput())
                        .latencyMs(executedToolCall.getLatencyMs())
                        .traceId(MDC.get("traceId"))
                        .build());
            }
        } else {
            String toolPlanQuery = (retrievalQuery != null && !retrievalQuery.isBlank()) ? retrievalQuery : message;
            toolPlan = structuredToolPlanner.plan(toolPlanQuery, req.getHistory(), enabledTools);
            Optional<OrganizationToolEntity> matchedTool = toolPlan.decision() == ToolPlanOutcome.Decision.EXECUTE
                    ? Optional.ofNullable(toolPlan.tool())
                    : Optional.empty();

            if (matchedTool.isPresent()) {
                OrganizationToolEntity tool = matchedTool.get();
                actionTriggered = true;
                boolean isHighRisk = "HIGH".equalsIgnoreCase(tool.getRiskLevel());
                requiresApproval = isHighRisk;
                recommendedPriority = isHighRisk ? "URGENT" : "HIGH";
                String execStatus = isHighRisk ? "PENDING_APPROVAL" : "SUCCEEDED";
                String sanitizedInput = "{\"channel\":\"" + safe(req.getChannel(), "WEB_TEXT_CHAT")
                        + "\",\"tool\":\"" + tool.getToolName() + "\"}";
                String verifiedOutput = isHighRisk
                        ? "{\"status\":\"PENDING_SUPERVISOR_APPROVAL\",\"policy\":\"HIGH_RISK_GATE\"}"
                        : "{\"status\":\"EXECUTED_VIA_SDK\",\"tool\":\"" + tool.getToolName() + "\"}";

                int latencyMs = 42;
                if (req.getConversationId() != null) {
                    toolExecutionRepository.save(ToolExecutionEntity.builder()
                            .id(UUID.randomUUID())
                            .conversationId(req.getConversationId())
                            .toolName(tool.getToolName())
                            .idempotencyKey("tool_exec:" + req.getConversationId() + ":" + UUID.randomUUID())
                            .status(execStatus)
                            .sanitizedInput(sanitizedInput)
                            .verifiedOutput(verifiedOutput)
                            .latencyMs(latencyMs)
                            .traceId(MDC.get("traceId"))
                            .build());
                }

                executedToolCall = ExecutedToolCallDto.builder()
                        .toolName(tool.getToolName())
                        .riskLevel(tool.getRiskLevel())
                        .status(execStatus)
                        .sanitizedInput(sanitizedInput)
                        .verifiedOutput(verifiedOutput)
                        .latencyMs(latencyMs)
                        .build();
            } else if (humanRequested || escalation.recommendHumanHandoff()) {
                recommendedPriority = "HIGH";
            }
        }

        // 4. Invoke the single global platform-active LLM Provider (with automatic failover)
        List<LlmChatMessage> promptMessages = promptAssemblyService.buildPromptMessages(
                agent, activeConfig, ragChunks, executedToolCall, humanRequested, req,
                escalation.promptGuidance(), toolPlan.slotFollowUpPrompt());
        LlmGenerationResult llmResult = strategy.generate(activeModel, promptMessages);
        if (llmResult.getContent() == null || llmResult.getContent().isBlank()) {
            var failoverOpt = platformLlmSettingsService.resolveFailoverStrategy(strategy.providerKey());
            if (failoverOpt.isPresent()) {
                LlmProviderStrategy failover = failoverOpt.get();
                log.info("Primary LLM {} unavailable; failing over to {} ({})",
                        strategy.providerKey(), failover.providerKey(), failover.defaultModel());
                llmResult = failover.generate(failover.defaultModel(), promptMessages);
            }
        }

        String rawContent = llmResult.getContent() != null ? llmResult.getContent() : "";
        boolean shouldEndCall = rawContent.contains("[END_CALL]") || isExplicitEndCallRequest(lower);
        if (rawContent.contains("[CREATE_TICKET]") || rawContent.contains("[ESCALATE_HUMAN]")) {
            humanRequested = true;
            recommendedPriority = "HIGH";
        }
        sentiment = resolveSentimentFromSignals(rawContent, sentiment);
        String detectedIntent = detectIntent(executedToolCall, humanRequested, shouldEndCall);

        String replyText = !rawContent.isBlank()
                ? stripControlSignals(rawContent)
                : buildDeterministicFallbackReply(agent, lower, ragChunks, executedToolCall, humanRequested, detectedIntent, toolPlan);

        String resolutionType = (humanRequested || requiresApproval)
                ? "ESCALATED_TO_HUMAN"
                : (actionTriggered ? "ACTION_COMPLETED" : "RESOLVED_BY_AI");

        String rollingSummary = buildRollingSummary(req.getCustomerName(), detectedIntent, executedToolCall, humanRequested, message);
        ConfidenceEvaluation confEval = evaluateConfidence(
                lower, activeConfig, sourcesUsed, executedToolCall, req.getVerifiedExternalContext(), toolPlan);

        return OrchestrateTurnResponseDto.builder()
                .replyText(replyText)
                .providerUsed(llmResult.getProviderUsed())
                .modelUsed(llmResult.getModelUsed())
                .llmFallbackUsed(llmResult.isFallbackUsed())
                .detectedIntent(detectedIntent)
                .sentiment(sentiment)
                .actionTriggered(actionTriggered)
                .requiresHumanInvolvement(humanRequested || requiresApproval || escalation.recommendHumanHandoff())
                .requiresSupervisorApproval(requiresApproval)
                .shouldEndCall(shouldEndCall)
                .recommendedTicketPriority(recommendedPriority)
                .recommendedResolutionType(resolutionType)
                .rollingSummary(rollingSummary)
                .resolvedLanguage(effectiveLang)
                .ragChunkSnippets(ragChunks)
                .sourcesUsed(sourcesUsed)
                .confidenceScore(confEval.score())
                .lowConfidence(confEval.lowConfidence())
                .clarificationNeeded(confEval.clarificationNeeded())
                .executedToolCall(executedToolCall)
                .build();
    }

    @Transactional(readOnly = true)
    public SummarizeConversationResponseDto summarizeConversation(SummarizeConversationRequestDto req) {
        String transcriptText = req.getTranscript() == null ? "" : req.getTranscript().stream()
                .map(m -> m.getRole().toUpperCase() + ": " + m.getContent())
                .reduce("", (a, b) -> a.isEmpty() ? b : a + "\n" + b);

        String combinedLower = transcriptText.toLowerCase();
        boolean hasTools = req.getToolCalls() != null && !req.getToolCalls().isEmpty();
        String detectedIntent = hasTools ? "WORKFLOW_ACTION" : "GENERAL_INQUIRY";
        String sentiment = detectSentiment(combinedLower);

        LlmProviderStrategy strategy = platformLlmSettingsService.resolveActiveStrategy();
        String modelName = platformLlmSettingsService.getActiveSelection().modelName();

        List<LlmChatMessage> messages = List.of(
                LlmChatMessage.builder()
                        .role("system")
                        .content("You are E-Desk's executive support summarizer. Produce a concise 2-sentence English summary covering the customer's question, AI resolution or tool actions executed, and whether human follow-up is needed. At the very end of your response, append exactly one tag: [FOLLOW_UP_REQUIRED] if any request remains unresolved or needs human follow-up, or [NO_FOLLOW_UP] if fully resolved. Optionally append [SENTIMENT:NEGATIVE] or [SENTIMENT:POSITIVE] if clearly applicable.")
                        .build(),
                LlmChatMessage.builder()
                        .role("user")
                        .content("Channel: " + safe(req.getChannel(), "WEB_TEXT_CHAT")
                                + "\nTool Calls: " + (hasTools ? String.join(", ", req.getToolCalls()) : "None")
                                + "\nTranscript:\n" + transcriptText)
                        .build()
        );

        LlmGenerationResult result = strategy.generate(modelName, messages);
        String rawSummary = result.getContent() != null ? result.getContent() : "";
        boolean requiresFollowUp = rawSummary.contains("[FOLLOW_UP_REQUIRED]");
        sentiment = resolveSentimentFromSignals(rawSummary, sentiment);
        if (requiresFollowUp && !hasTools) {
            detectedIntent = "HUMAN_ESCALATION";
        }
        String summary = !rawSummary.isBlank()
                ? stripControlSignals(rawSummary)
                : buildFallbackFinalSummary(detectedIntent, req.getToolCalls(), req.getTranscript());

        return SummarizeConversationResponseDto.builder()
                .summary(summary)
                .detectedIntent(detectedIntent)
                .sentiment(sentiment)
                .requiresHumanFollowUp(requiresFollowUp)
                .providerUsed(result.getProviderUsed())
                .build();
    }

    protected Optional<OrganizationToolEntity> matchTool(String lower, List<OrganizationToolEntity> enabledTools) {
        ToolPlanOutcome outcome = structuredToolPlanner.plan(lower, List.of(), enabledTools);
        return outcome.decision() == ToolPlanOutcome.Decision.EXECUTE
                ? Optional.ofNullable(outcome.tool())
                : Optional.empty();
    }

    private String detectIntent(ExecutedToolCallDto toolCall, boolean humanRequested, boolean shouldEndCall) {
        if (shouldEndCall) return "CALL_CLOSING";
        if (humanRequested) return "HUMAN_ESCALATION";
        if (toolCall != null && toolCall.getToolName() != null && !toolCall.getToolName().isBlank()) {
            return "ACTION_" + toolCall.getToolName().toUpperCase().replaceAll("[^A-Z0-9_]", "_");
        }
        return "GENERAL_INQUIRY";
    }

    private String detectSentiment(String lower) {
        if (lower.contains("angry") || lower.contains("terrible") || lower.contains("worst")
                || lower.contains("fraud") || lower.contains("unacceptable") || lower.contains("urgent")) {
            return "NEGATIVE";
        }
        if (lower.contains("thank") || lower.contains("great") || lower.contains("awesome") || lower.contains("appreciate")) {
            return "POSITIVE";
        }
        return "NEUTRAL";
    }

    protected String buildDeterministicFallbackReply(
            AiAgentEntity agent, String lower, List<String> ragChunks,
            ExecutedToolCallDto toolCall, boolean humanRequested, String intent) {
        return buildDeterministicFallbackReply(agent, lower, ragChunks, toolCall, humanRequested, intent, null);
    }

    protected String buildDeterministicFallbackReply(
            AiAgentEntity agent, String lower, List<String> ragChunks,
            ExecutedToolCallDto toolCall, boolean humanRequested, String intent, ToolPlanOutcome toolPlan) {
        if (toolPlan != null && toolPlan.decision() == ToolPlanOutcome.Decision.ASK_MISSING_SLOT) {
            String toolLabel = toolPlan.tool() != null
                    ? toolPlan.tool().getToolName().replace("_", " ")
                    : "request";
            if ("reference_id".equals(toolPlan.missingSlotName())) {
                return "I would be happy to check that for you. Could you please share your booking, order, or reference number?";
            }
            return "Before I proceed with your " + toolLabel + " request, could you please share your "
                    + (toolPlan.missingSlotName() != null ? toolPlan.missingSlotName().replace("_", " ") : "reference details") + "?";
        }
        if (toolCall != null) {
            String cleanTool = toolCall.getToolName().replace("_", " ");
            if ("PENDING_APPROVAL".equals(toolCall.getStatus())) {
                return "I have initiated your " + cleanTool + " request and routed a priority ticket for supervisor approval.";
            }
            return "I have completed the " + cleanTool + " request and logged a tracking ticket for your reference. Is there anything else I can help you with?";
        }
        if (humanRequested) {
            return "I have escalated your conversation to a human support specialist and created a support ticket so our team can assist you right away.";
        }
        if (isExplicitEndCallRequest(lower)) {
            return "Thank you for calling! Goodbye and have a wonderful day.";
        }
        if (isPoliteClosing(lower)) {
            return "You're very welcome! Have a wonderful day, and feel free to reach out anytime.";
        }
        if (isDissatisfactionOrCorrection(lower)) {
            return "I apologize for missing the mark. Could you please share what you'd like help with, or would you prefer to speak with a human specialist?";
        }
        if (isLanguageQuestion(lower)) {
            String lang = (agent != null && agent.getDefaultLanguage() != null && !agent.getDefaultLanguage().isBlank())
                    ? agent.getDefaultLanguage() : "English";
            return "Our primary support language is " + lang + ". Please let me know how I can help you today.";
        }
        if (isPersonalLookupOrStatusQuery(lower)) {
            return "I'd be happy to help check your booking or status. Could you please share your booking reference number, or let me know if you'd like me to connect you with a human specialist?";
        }
        if (!ragChunks.isEmpty()) {
            // Strip internal [SOURCE_TYPE · Title] bracket prefix so spoken TTS sounds completely natural
            String cleanFact = ragChunks.get(0).replaceFirst("^\\[[^\\]]+\\]\\s*", "").trim();
            return cleanFact;
        }
        return "I don't have verified information on that specific detail yet. Could you share a bit more context or clarify your question, or would you like me to connect you with a human specialist?";
    }

    private record RagRetrievalOutcome(List<String> chunks, List<RagSourceDto> sources) {}
    private record ConfidenceEvaluation(double score, boolean lowConfidence, boolean clarificationNeeded) {}

    private RagRetrievalOutcome retrieveSourcesAndChunks(String query, int topK) {
        List<RagSourceDto> rich = ragRetrievalService.retrieveRichPublicHits(query, topK);
        if (rich != null && !rich.isEmpty()) {
            List<String> chunks = rich.stream()
                    .map(s -> {
                        String hdr = (s.getSectionHeading() != null && !s.getSectionHeading().isBlank()
                                && !s.getSectionHeading().equalsIgnoreCase(s.getTitle()))
                                ? s.getSourceType() + " · " + s.getTitle() + " — " + s.getSectionHeading()
                                : s.getSourceType() + " · " + s.getTitle();
                        return "[" + hdr + "] " + s.getSnippet();
                    })
                    .toList();
            return new RagRetrievalOutcome(chunks, rich);
        }
        List<String> legacyChunks = ragRetrievalService.retrieveRelevantPublicChunks(query, topK);
        if (legacyChunks == null || legacyChunks.isEmpty()) {
            return new RagRetrievalOutcome(List.of(), List.of());
        }
        List<RagSourceDto> derivedSources = legacyChunks.stream()
                .map(c -> RagSourceDto.builder()
                        .title(c.startsWith("[") && c.contains("]") ? c.substring(1, c.indexOf(']')) : "Knowledge Base")
                        .sourceType("KNOWLEDGE_BASE")
                        .versionNumber(1)
                        .snippet(c.replaceFirst("^\\[[^\\]]+\\]\\s*", "").trim())
                        .score(0.75)
                        .build())
                .toList();
        return new RagRetrievalOutcome(legacyChunks, derivedSources);
    }

    private ConfidenceEvaluation evaluateConfidence(
            String lower,
            AiConfigVersionEntity activeConfig,
            List<RagSourceDto> sourcesUsed,
            ExecutedToolCallDto toolCall,
            String verifiedExternalContext,
            ToolPlanOutcome toolPlan) {
        double threshold = (activeConfig != null && activeConfig.getConfidenceThreshold() != null)
                ? activeConfig.getConfidenceThreshold().doubleValue()
                : 0.70;
        if (toolCall != null && !"FAILED".equalsIgnoreCase(toolCall.getStatus())) {
            return new ConfidenceEvaluation(0.95, false, false);
        }
        if (verifiedExternalContext != null && !verifiedExternalContext.isBlank()) {
            return new ConfidenceEvaluation(0.90, false, false);
        }
        if (toolPlan != null && toolPlan.decision() == ToolPlanOutcome.Decision.ASK_MISSING_SLOT) {
            return new ConfidenceEvaluation(0.45, true, true);
        }
        if (sourcesUsed != null && !sourcesUsed.isEmpty()) {
            double maxScore = sourcesUsed.stream().mapToDouble(RagSourceDto::getScore).max().orElse(0.6);
            double normalized = Math.min(0.96, Math.max(0.55, maxScore));
            boolean low = normalized < threshold;
            return new ConfidenceEvaluation(Math.round(normalized * 100.0) / 100.0, low, low);
        }
        if (isPoliteClosing(lower) || isGreeting(lower) || isExplicitEndCallRequest(lower)) {
            return new ConfidenceEvaluation(0.92, false, false);
        }
        return new ConfidenceEvaluation(0.25, true, true);
    }

    private boolean isGreeting(String lower) {
        if (lower == null) return false;
        String cleaned = lower.replaceAll("[^a-z\\s]", "").trim();
        return cleaned.equals("hi") || cleaned.equals("hello") || cleaned.equals("hey")
                || cleaned.equals("good morning") || cleaned.equals("good afternoon") || cleaned.equals("good evening");
    }

    private boolean isPersonalLookupOrStatusQuery(String lower) {
        if (lower == null) return false;
        return lower.contains("status")
                || lower.contains("availability")
                || lower.contains("available")
                || lower.contains("my booking")
                || lower.contains("my order")
                || lower.contains("my refund")
                || lower.contains("my room");
    }

    private boolean isExplicitEndCallRequest(String lower) {
        if (lower == null || lower.isBlank()) return false;
        String cleaned = lower.replaceAll("[^\\p{L}\\p{M}\\s]", " ").replaceAll("\\s+", " ").trim();
        return cleaned.contains("end the call")
                || cleaned.contains("end call")
                || cleaned.contains("cut the call")
                || cleaned.contains("cut to the call")
                || cleaned.contains("cut call")
                || cleaned.contains("hang up")
                || cleaned.contains("disconnect the call")
                || cleaned.contains("close the call")
                || cleaned.contains("stop the call")
                || cleaned.equals("bye")
                || cleaned.equals("goodbye")
                || cleaned.equals("disconnect")
                || cleaned.contains("కాల్ కట్")
                || cleaned.contains("కాల్ ఆప")
                || cleaned.contains("కాల్ ఎండ్");
    }

    private boolean isPoliteClosing(String lower) {
        if (lower == null) return false;
        String cleaned = lower.replaceAll("[^\\p{L}\\p{M}\\s]", " ").replaceAll("\\s+", " ").trim();
        return cleaned.equals("no thanks")
                || cleaned.equals("no thank you")
                || cleaned.equals("thanks")
                || cleaned.equals("thank you")
                || cleaned.equals("that is all")
                || cleaned.equals("thats all")
                || cleaned.equals("nothing else")
                || cleaned.equals("all good")
                || cleaned.equals("im good");
    }

    private boolean isDissatisfactionOrCorrection(String lower) {
        if (lower == null) return false;
        return lower.contains("not the answer")
                || lower.contains("not what i asked")
                || lower.contains("didn't answer")
                || lower.contains("did not answer")
                || lower.contains("wrong answer")
                || lower.contains("not what i meant");
    }

    private boolean isLanguageQuestion(String lower) {
        if (lower == null) return false;
        return lower.contains("only english")
                || lower.contains("other language")
                || lower.contains("what language")
                || lower.contains("which language")
                || lower.contains("speak hindi")
                || lower.contains("speak tamil")
                || lower.contains("speak telugu")
                || lower.contains("speak spanish")
                || lower.contains("speak french");
    }

    private String buildRollingSummary(
            String customerName, String intent, ExecutedToolCallDto toolCall, boolean humanRequested, String latestMessage) {
        String actor = (customerName != null && !customerName.isBlank()) ? customerName : "Customer";
        String snippet = latestMessage.length() > 110 ? latestMessage.substring(0, 110) + "..." : latestMessage;
        if (toolCall != null) {
            return actor + " requested " + intent.replace("_", " ").toLowerCase()
                    + ". Executed tool `" + toolCall.getToolName() + "` (" + toolCall.getStatus() + "). Latest: \"" + snippet + "\"";
        }
        if (humanRequested) {
            return actor + " requested human involvement (" + intent.replace("_", " ").toLowerCase()
                    + "). Escalated to support ticket queue. Latest: \"" + snippet + "\"";
        }
        return actor + " asked about " + intent.replace("_", " ").toLowerCase()
                + " — resolved directly by AI without ticket creation. Latest: \"" + snippet + "\"";
    }

    private String buildFallbackFinalSummary(String intent, List<String> toolCalls, List<LlmChatMessage> transcript) {
        int turns = transcript != null ? transcript.size() : 0;
        String toolsPart = (toolCalls != null && !toolCalls.isEmpty())
                ? " Tool actions recorded: " + String.join(", ", toolCalls) + "."
                : " Resolved via AI Q&A with no external workflow actions required.";
        return "Support interaction (" + turns + " messages) covering " + intent.replace("_", " ").toLowerCase() + "." + toolsPart;
    }

    private String safe(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value : fallback;
    }
}
