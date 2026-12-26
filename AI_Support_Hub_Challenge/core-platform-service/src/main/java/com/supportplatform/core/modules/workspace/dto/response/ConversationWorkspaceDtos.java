package com.supportplatform.core.modules.workspace.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ConversationWorkspaceDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LinkedTicketBadgeDto {
        private UUID ticketId;
        private String ticketNumber;
        private String status;
        private String priority;
        private String subject;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConversationSummaryDto {
        private UUID id;
        private UUID customerId;
        private String customerName;
        private String channelType;
        private String status;
        private boolean aiHandled;
        private String ownershipState;
        private UUID assignedAgentId;
        private String summary;
        private String detectedIntent;
        private String sentiment;
        private String resolutionType;
        private int durationSeconds;
        private BigDecimal creditsBilled;
        private int messageCount;
        private int toolCallCount;
        private LinkedTicketBadgeDto linkedTicket;
        private String createdAtUtc;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConversationMessageDto {
        private UUID id;
        private String senderType;
        private String senderName;
        private String channelType;
        private String content;
        private List<Map<String, Object>> sources;
        private Double confidenceScore;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConversationToolCallDto {
        private UUID id;
        private UUID ticketId;
        private String toolName;
        private String riskLevel;
        private String status;
        private String sanitizedInput;
        private String verifiedOutput;
        private int latencyMs;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConversationDetailDto {
        private ConversationSummaryDto conversation;
        private List<ConversationMessageDto> messages;
        private List<ConversationToolCallDto> toolCalls;
    }
}
