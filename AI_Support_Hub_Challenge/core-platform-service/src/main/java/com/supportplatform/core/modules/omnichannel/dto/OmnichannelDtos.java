package com.supportplatform.core.modules.omnichannel.dto;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class OmnichannelDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicOrganizationChannelsDto {
        private String tenantKey;
        private String organizationName;
        private String industryType;
        private List<PublicChannelItemDto> enabledChannels;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicChannelItemDto {
        private String channelType;
        private String displayName;
        private String providerName;
        private String endpointAddress;
        private String welcomeMessage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InboundChannelRequestDto {
        private UUID conversationId;
        @NotBlank(message = "Customer handle (phone, email, or session ID) is required")
        private String senderHandle;
        private String senderName;
        @NotBlank(message = "Message content or speech transcript is required")
        private String message;
        private String subject;
        private String hostSessionToken;
        private String dtmfDigits;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NormalizedInboundMessage {
        private String tenantKey;
        private ChannelType channelType;
        private UUID conversationId;
        private String senderHandle;
        private String senderName;
        private String normalizedText;
        private String subject;
        private boolean preAuthenticatedSession;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OmnichannelReplyResponseDto {
        private UUID conversationId;
        private UUID customerId;
        private UUID ticketId;
        private String ticketNumber;
        private String trackingToken;
        private UUID approvalRequestId;
        private String channelType;
        private String conversationState; // AI_ACTIVE, AWAITING_VERIFICATION, AWAITING_CONFIRMATION, AWAITING_HUMAN_APPROVAL, HUMAN_TAKEOVER
        private String ownershipState; // AI_ACTIVE, HUMAN_REQUESTED, HUMAN_ACTIVE, COMPLETED
        private String activeAgentName;
        private Integer estimatedWaitMinutes;
        private String verificationLevel; // UNVERIFIED, SESSION_VERIFIED, OTP_VERIFIED, EMAIL_VERIFIED
        private String replyText;
        private String voiceTtsPrompt;
        private Map<String, Object> channelPayload;
        private String timestampUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OtpRequestDto {
        @NotBlank
        private String channelType;
        @NotBlank
        private String senderHandle;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OtpConfirmDto {
        @NotBlank
        private String channelType;
        @NotBlank
        private String senderHandle;
        @NotBlank
        private String otpCode;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecordStreamedVoiceTurnRequestDto {
        private String conversationId;
        @NotBlank(message = "senderHandle is required")
        private String senderHandle;
        private String senderName;
        private String customerMessage;
        private String aiReply;
        private String detectedIntent;
        private String sentiment;
        private String resolutionType;
        private String rollingSummary;
        private Boolean actionTriggered;
        private Boolean requiresHumanInvolvement;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FinalizeVoiceCallRequestDto {
        private String conversationId;
        private String senderHandle;
        private String senderName;
        private Long connectedSeconds;
        private String language;
    }
}
