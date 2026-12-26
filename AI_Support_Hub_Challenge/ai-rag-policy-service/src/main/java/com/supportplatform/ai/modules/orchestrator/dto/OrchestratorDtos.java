package com.supportplatform.ai.modules.orchestrator.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

public class OrchestratorDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LlmChatMessage {
        private String role; // system, user, assistant
        private String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LlmGenerationResult {
        private String providerUsed;
        private String modelUsed;
        private String content;
        private boolean fallbackUsed;
        private long latencyMs;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrchestrateTurnRequestDto {
        private UUID conversationId;
        @NotBlank
        private String customerMessage;
        private String customerName;
        private String channel;
        private boolean customerVerified;
        private String interruptedAssistantPrefix;
        private String preferredLanguage;
        private List<LlmChatMessage> history;
        private ExecutedToolCallDto preExecutedToolCall;
        private String verifiedExternalContext;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExecutedToolCallDto {
        private String toolName;
        private String riskLevel;
        private String status; // SUCCEEDED, PENDING_APPROVAL, FAILED
        private String sanitizedInput;
        private String verifiedOutput;
        private int latencyMs;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RagSourceDto {
        private UUID documentId;
        private String title;
        private String sourceType;
        private Integer versionNumber;
        private String sectionHeading;
        private String snippet;
        private double score;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrchestrateTurnResponseDto {
        private String replyText;
        private String providerUsed;
        private String modelUsed;
        private boolean llmFallbackUsed;
        private String detectedIntent;
        private String sentiment;
        private boolean actionTriggered;
        private boolean requiresHumanInvolvement;
        private boolean requiresSupervisorApproval;
        private boolean shouldEndCall;
        private String recommendedTicketPriority;
        private String recommendedResolutionType; // RESOLVED_BY_AI, ACTION_COMPLETED, ESCALATED_TO_HUMAN
        private String rollingSummary;
        private String resolvedLanguage;
        private List<String> ragChunkSnippets;
        private List<RagSourceDto> sourcesUsed;
        private Double confidenceScore;
        private Boolean lowConfidence;
        private Boolean clarificationNeeded;
        private ExecutedToolCallDto executedToolCall;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SummarizeConversationRequestDto {
        private UUID conversationId;
        private String channel;
        private List<LlmChatMessage> transcript;
        private List<String> toolCalls;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SummarizeConversationResponseDto {
        private String summary;
        private String detectedIntent;
        private String sentiment;
        private Boolean requiresHumanFollowUp;
        private String providerUsed;
    }
}
