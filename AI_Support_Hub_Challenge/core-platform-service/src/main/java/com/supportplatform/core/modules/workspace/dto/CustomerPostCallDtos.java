package com.supportplatform.core.modules.workspace.dto;

import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketAttachmentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketStatusHistoryDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

public final class CustomerPostCallDtos {

    private CustomerPostCallDtos() {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CommunicationPreferencesDto {
        private Boolean emailOptIn;
        private Boolean whatsappOptIn;
        private Boolean smsOptIn;
        private Boolean voiceCallbackOptIn;
        private String preferredChannel;
        private String preferredLanguage;
        private String quietHoursStart;
        private String quietHoursEnd;
        private String consentSource;
        private String consentRecordedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LinkedChannelIdentityDto {
        private String channelType;
        private String externalHandle;
        private String verificationLevel;
        private String verifiedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CrossChannelInteractionDto {
        private UUID conversationId;
        private String channelType;
        private String status;
        private String ownershipState;
        private String summary;
        private int messageCount;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UnifiedCustomerHistoryDto {
        private UUID customerId;
        private String customerName;
        private String primaryPhone;
        private String primaryEmail;
        private String verificationStatus;
        private List<LinkedChannelIdentityDto> linkedIdentities;
        private CommunicationPreferencesDto preferences;
        private List<CrossChannelInteractionDto> recentInteractions;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OutboundNotificationDto {
        private UUID id;
        private String channelType;
        private String recipientHandle;
        private String subject;
        private String messagePreview;
        private String trackingUrl;
        private String deliveryStatus;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CallbackRequestDto {
        private UUID id;
        private String callbackPhone;
        private String preferredWindow;
        private String notes;
        private String status;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicTicketSummaryDto {
        private UUID id;
        private String ticketNumber;
        private String subject;
        private String status;
        private String priority;
        private String categoryName;
        private String sourceChannel;
        private String assignedAgentName;
        private String resolutionSummary;
        private String slaDueAtUtc;
        private int unreadUpdates;
        private Integer csatRating;
        private String createdAtUtc;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicTicketMessageDto {
        private UUID id;
        private String source; // CONVERSATION | PUBLIC_COMMENT
        private String senderType; // CUSTOMER | AGENT | AI | SYSTEM
        private String senderName;
        private String content;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicTicketDetailDto {
        private UUID id;
        private String ticketNumber;
        private String subject;
        private String status;
        private String priority;
        private String categoryName;
        private String sourceChannel;
        private String customerName;
        private String customerHandle;
        private String departmentName;
        private String assignedAgentName;
        private String conversationSummary;
        private String resolutionSummary;
        private String slaDueAtUtc;
        private int slaResolutionMinutes;
        private Integer csatRating;
        private String csatFeedback;
        private List<PublicTicketMessageDto> timeline;
        private List<TicketStatusHistoryDto> statusHistory;
        private List<TicketAttachmentDto> attachments;
        private List<CallbackRequestDto> callbacks;
        private List<OutboundNotificationDto> notifications;
        private CommunicationPreferencesDto preferences;
        private List<CrossChannelInteractionDto> crossChannelHistory;
        private String createdAtUtc;
        private String updatedAtUtc;
        private String resolvedAtUtc;
        private String closedAtUtc;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CustomerReplyRequest {
        private String message;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CustomerCallbackRequest {
        private String callbackPhone;
        private String preferredWindow;
        private String notes;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CustomerResolutionFeedbackRequest {
        private Boolean confirmedResolved;
        private Integer csatRating;
        private String feedback;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketTrackOtpRequest {
        private String ticketNumber;
        private String contactHandle;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketTrackOtpVerifyRequest {
        private String ticketNumber;
        private String contactHandle;
        private String otpCode;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketTrackSessionResponse {
        private String trackingToken;
        private String expiresAtUtc;
        private PublicTicketDetailDto ticket;
    }
}
