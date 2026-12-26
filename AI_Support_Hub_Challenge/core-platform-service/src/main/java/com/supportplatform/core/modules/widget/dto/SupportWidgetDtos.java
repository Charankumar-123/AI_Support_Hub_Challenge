package com.supportplatform.core.modules.widget.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SupportWidgetDtos {

    private SupportWidgetDtos() {}

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateConversationRequest {
        @Size(max = 200)
        private String title;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SendMessageRequest {
        @Size(max = 8000)
        private String content;
        private List<UUID> attachmentIds;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateTicketFromConversationRequest {
        @Size(max = 250)
        private String subject;
        @Size(max = 4000)
        private String description;
        @Size(max = 48)
        private String category;
        @Size(max = 24)
        private String priority;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RequestHumanHandoffRequest {
        @Size(max = 500)
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetHandoffResponseDto {
        private UUID conversationId;
        private String ownershipState;
        private String activeAgentName;
        private Integer estimatedWaitMinutes;
        private WidgetTicketSummaryDto ticket;
        private WidgetMessageDto systemMessage;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TypingPayload {
        private UUID conversationId;
        private String token;
        @JsonProperty("isTyping")
        private boolean isTyping;
        private String senderType;
        private String senderName;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetAttachmentDto {
        private UUID id;
        private UUID conversationId;
        private UUID messageId;
        private String originalFilename;
        private String contentType;
        private Long fileSize;
        @JsonProperty("image")
        private boolean image;
        private String url;
        private String createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetMessageDto {
        private UUID id;
        private UUID conversationId;
        private String senderType;
        private String senderName;
        private String content;
        private List<WidgetAttachmentDto> attachments;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private Map<String, Object> actionPrompt;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private List<Map<String, Object>> sources;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private Double confidenceScore;
        private String createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetTicketSummaryDto {
        private UUID id;
        private String ticketNumber;
        private String subject;
        private String category;
        private String priority;
        private String status;
        private String createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetConversationSummaryDto {
        private UUID id;
        private String tenantId;
        private UUID customerId;
        private String customerName;
        private String customerEmail;
        private String title;
        private String status;
        private UUID ticketId;
        private String ticketNumber;
        private String lastMessagePreview;
        private String createdAt;
        private String updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetConversationDetailDto {
        private UUID id;
        private String tenantId;
        private UUID customerId;
        private String customerName;
        private String customerEmail;
        private String title;
        private String status;
        private String ownershipState;
        private String activeAgentName;
        private UUID ticketId;
        private String ticketNumber;
        private String lastMessagePreview;
        private String createdAt;
        private String updatedAt;
        private List<WidgetMessageDto> messages;
        private List<WidgetTicketSummaryDto> tickets;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetCreateTicketResponseDto {
        private WidgetTicketSummaryDto ticket;
        private WidgetConversationSummaryDto conversation;
        private WidgetMessageDto systemMessage;
    }
}
