package com.supportplatform.core.modules.workspace.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

public class TicketAndApprovalDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketSummaryDto {
        private UUID id;
        private String ticketNumber;
        private String subject;
        private String status;
        private String priority;
        private String channelType;
        private String customerName;
        private String customerHandle;
        private String departmentName;
        private UUID assignedAgentId;
        private String assignedAgentName;
        private Long version;
        private String createdAtUtc;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketDetailDto {
        private UUID id;
        private String ticketNumber;
        private String subject;
        private String status;
        private String priority;
        private String channelType;
        private UUID customerId;
        private String customerName;
        private String customerEmail;
        private String customerPhone;
        private String customerVerificationStatus;
        private UUID departmentId;
        private String departmentName;
        private UUID assignedAgentId;
        private String assignedAgentName;
        private String resolutionSummary;
        private String conversationSummary;
        private Long version;
        private List<TicketCommentDto> comments;
        private List<ConversationMessageDto> conversationMessages;
        private String createdAtUtc;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketCommentDto {
        private UUID id;
        private String authorName;
        private String authorRole;
        private String body;
        private Boolean isInternal;
        private String channelType;
        private String createdAtUtc;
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
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateTicketRequestDto {
        @NotBlank
        private String customerName;
        private String customerEmail;
        private String customerPhone;
        @NotBlank
        private String subject;
        private String priority;
        private String channelType;
        private UUID departmentId;
        private String initialMessage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateTicketRequestDto {
        private String status;
        private String priority;
        private UUID assignedAgentId;
        private String resolutionSummary;
        private Long expectedVersion;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddTicketCommentRequestDto {
        @NotBlank
        private String body;
        private Boolean isInternal;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApprovalRequestDto {
        private UUID id;
        private UUID ticketId;
        private UUID conversationId;
        private String customerName;
        private String toolName;
        private String riskLevel;
        private String actionSummary;
        private String sanitizedPayload;
        private String status;
        private String decidedByName;
        private String decisionReason;
        private Long version;
        private String createdAtUtc;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApprovalDecisionRequestDto {
        @NotBlank(message = "Decision must be APPROVED or REJECTED")
        private String decision;
        @NotBlank(message = "Decision reason is required for audit compliance")
        private String decisionReason;
        private Long expectedVersion;
    }
}
