package com.supportplatform.core.modules.workspace.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Phase2AgentAndTakeoverDtos {

    private Phase2AgentAndTakeoverDtos() {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentSkillDto {
        private String skillCode;
        private Integer proficiencyLevel;
        private Boolean primarySkill;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentRosterItemDto {
        private UUID userId;
        private String fullName;
        private String email;
        private String roleCode;
        private String availabilityStatus;
        private String statusReason;
        private boolean online;
        private Instant lastHeartbeatAt;
        private Instant lastAssignedAt;
        private long roundRobinSeq;
        private int activeTicketCount;
        private int maxConcurrentTickets;
        private int activeConversationCount;
        private int maxConcurrentConversations;
        private String shiftStartTime;
        private String shiftEndTime;
        private String timezoneId;
        private String workingDays;
        private String supportedLanguages;
        private boolean withinShift;
        private int routingWeight;
        private boolean autoAcceptEnabled;
        private boolean eligibleForAutoRoute;
        private List<AgentSkillDto> skills;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateAvailabilityRequest {
        private String status;
        private String reason;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentHeartbeatRequest {
        private String activeSessionId;
        private Boolean online;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateAgentProfileRequest {
        private Integer maxConcurrentTickets;
        private Integer maxConcurrentConversations;
        private String shiftStartTime;
        private String shiftEndTime;
        private String timezoneId;
        private String workingDays;
        private String supportedLanguages;
        private Integer routingWeight;
        private Boolean autoAcceptEnabled;
        private List<AgentSkillDto> skills;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RouteTicketRequest {
        private String method;
        private UUID targetAgentId;
        private UUID targetTeamId;
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketAssignmentResultDto {
        private UUID ticketId;
        private String ticketNumber;
        private UUID assignedAgentId;
        private String assignedAgentName;
        private UUID assignedTeamId;
        private String assignmentMethod;
        private double routingScore;
        private String routingReason;
        private long queueWaitSeconds;
        private boolean queuedWaitingForAgent;
        private String status;
        private Instant assignedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TicketAssignmentHistoryDto {
        private UUID id;
        private UUID ticketId;
        private UUID assignedAgentId;
        private String assignedAgentName;
        private UUID assignedTeamId;
        private UUID assignedByUserId;
        private String assignmentMethod;
        private BigDecimal routingScore;
        private String routingReason;
        private long queueWaitSeconds;
        private boolean active;
        private Instant assignedAt;
        private Instant unassignedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConversationOwnershipDto {
        private UUID conversationId;
        private String ownershipState;
        private UUID activeAgentId;
        private String activeAgentName;
        private UUID previousAgentId;
        private String escalationReason;
        private String aiSummary;
        private Instant queuedAt;
        private Instant takenOverAt;
        private Instant releasedAt;
        private Instant completedAt;
        private long queueWaitSeconds;
        private long stateSequence;
        private long version;
        private int estimatedWaitMinutes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TakeoverQueueItemDto {
        private UUID conversationId;
        private UUID customerId;
        private String customerName;
        private String customerHandle;
        private String channelType;
        private String ownershipState;
        private UUID activeAgentId;
        private String activeAgentName;
        private String escalationReason;
        private String aiSummary;
        private Instant queuedAt;
        private long waitSeconds;
        private long stateSequence;
        private long version;
        private String linkedTicketNumber;
        private String linkedTicketPriority;
        private String latestMessagePreview;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RequestHumanTakeoverRequest {
        private String reason;
        private String aiSummary;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentReplyRequest {
        private String content;
        private Boolean speakVoice;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransferConversationRequest {
        private UUID targetAgentId;
        private String reason;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReleaseToAiRequest {
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentTransferHistoryDto {
        private UUID id;
        private UUID conversationId;
        private UUID ticketId;
        private String fromOwnerType;
        private UUID fromAgentId;
        private String fromAgentName;
        private String toOwnerType;
        private UUID toAgentId;
        private String toAgentName;
        private String transferType;
        private String reason;
        private UUID actorUserId;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicMessageDto {
        private UUID id;
        private String senderType;
        private String senderName;
        private String content;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicConversationPollDto {
        private UUID conversationId;
        private String ownershipState;
        private UUID activeAgentId;
        private String activeAgentName;
        private int estimatedWaitMinutes;
        private long stateSequence;
        private List<PublicMessageDto> messages;
    }
}
