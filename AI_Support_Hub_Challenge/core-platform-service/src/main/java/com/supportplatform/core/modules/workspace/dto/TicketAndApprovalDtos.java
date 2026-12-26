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
        private String categoryCode;
        private String categoryName;
        private String sourceChannel;
        private UUID assignedAgentId;
        private String assignedAgentName;
        private Long version;
        private boolean agentUnreadCustomerReply;
        private int customerUnreadUpdates;
        private Integer csatRating;
        private String slaDueAtUtc;
        private String createdAtUtc;
        private String updatedAtUtc;
        private String assignedAtUtc;
        private String resolvedAtUtc;
        private String closedAtUtc;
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
        private UUID categoryId;
        private String categoryCode;
        private String categoryName;
        private String sourceChannel;
        private UUID parentTicketId;
        private UUID assignedAgentId;
        private String assignedAgentName;
        private String resolutionSummary;
        private String conversationSummary;
        private Long version;
        private boolean agentUnreadCustomerReply;
        private int customerUnreadUpdates;
        private Integer csatRating;
        private String csatFeedback;
        private String slaDueAtUtc;
        private List<CustomerPostCallDtos.CallbackRequestDto> callbacks;
        private List<CustomerPostCallDtos.OutboundNotificationDto> notifications;
        private List<TicketCommentDto> comments;
        private List<ConversationMessageDto> conversationMessages;
        private List<TicketActivityDto> activities;
        private List<TicketStatusHistoryDto> statusHistory;
        private List<TicketAttachmentDto> attachments;
        private List<LinkedTicketItemDto> linkedTickets;
        private List<LinkedConversationItemDto> linkedConversations;
        private List<DuplicateTicketCandidateDto> duplicateCandidates;
        private String createdAtUtc;
        private String updatedAtUtc;
        private String assignedAtUtc;
        private String firstRespondedAtUtc;
        private String resolvedAtUtc;
        private String closedAtUtc;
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
        private String categoryCode;
        private String channelType;
        private UUID departmentId;
        private UUID conversationId;
        private UUID assignedAgentId;
        private String initialMessage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateTicketRequestDto {
        private String status;
        private String priority;
        private String categoryCode;
        private UUID assignedAgentId;
        private String resolutionSummary;
        private String statusReason;
        private Long expectedVersion;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AssignTicketRequestDto {
        private UUID agentId;
        private Long expectedVersion;
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketCategoryDto {
        private UUID id;
        private String code;
        private String name;
        private String description;
        private String defaultPriority;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AssignableAgentDto {
        private UUID id;
        private String fullName;
        private String email;
        private String roleCode;
        private long activeTicketCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketActivityDto {
        private UUID id;
        private String activityType;
        private String actorName;
        private String actorRole;
        private String description;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketStatusHistoryDto {
        private UUID id;
        private String fromStatus;
        private String toStatus;
        private String changedByName;
        private String reason;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketAttachmentDto {
        private UUID id;
        private UUID ticketId;
        private String fileName;
        private String contentType;
        private String mediaKind;
        private Long fileSizeBytes;
        private String uploadedByName;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UploadAttachmentRequestDto {
        @NotBlank(message = "fileName is required")
        private String fileName;
        @NotBlank(message = "contentType is required")
        private String contentType;
        @NotBlank(message = "dataBase64 is required")
        private String dataBase64;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LinkedTicketItemDto {
        private UUID linkId;
        private UUID ticketId;
        private String ticketNumber;
        private String subject;
        private String status;
        private String priority;
        private String linkType;
        private String direction;
        private String notes;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LinkTicketRequestDto {
        private UUID targetTicketId;
        private String targetTicketNumber;
        @NotBlank(message = "linkType is required")
        private String linkType;
        private String notes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LinkedConversationItemDto {
        private UUID conversationId;
        private String channelType;
        private String status;
        private String summary;
        private String linkReason;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LinkConversationRequestDto {
        private UUID conversationId;
        private String linkReason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DuplicateTicketCandidateDto {
        private UUID ticketId;
        private String ticketNumber;
        private String subject;
        private String status;
        private String priority;
        private int similarityScore;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddTicketCommentRequestDto {
        @NotBlank
        private String body;
        private Boolean isInternal;
        private Boolean requestCustomerInfo;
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
