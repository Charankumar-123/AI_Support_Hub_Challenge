package com.supportplatform.core.modules.workspace.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

public class TenantAgentDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InviteAgentRequestDto {
        @NotBlank(message = "Agent full name is required")
        @Size(min = 2, max = 120)
        private String fullName;

        @NotBlank(message = "Agent email is required")
        @Email(message = "Valid agent email is required")
        private String email;

        @Size(max = 32)
        private String phone;

        @NotBlank(message = "Role code is required")
        @Pattern(
                regexp = "(?i)^(SUPPORT_AGENT|SUPERVISOR|SUPPORT_MANAGER|ORG_ADMIN)$",
                message = "Role must be SUPPORT_AGENT, SUPERVISOR, SUPPORT_MANAGER, or ORG_ADMIN"
        )
        private String roleCode;

        @Size(max = 40)
        private String employeeCode;

        private UUID teamId;
        private List<UUID> departmentIds;

        @Size(max = 120)
        private String supportedLanguages;

        @Min(1) @Max(50)
        private Integer maxConcurrentTickets;

        @Min(1) @Max(20)
        private Integer maxConcurrentConversations;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateTenantAgentRequestDto {
        @Size(min = 2, max = 120)
        private String fullName;

        @Size(max = 32)
        private String phone;

        @Size(max = 40)
        private String employeeCode;

        @Pattern(
                regexp = "(?i)^(SUPPORT_AGENT|SUPERVISOR|SUPPORT_MANAGER|ORG_ADMIN)$",
                message = "Role must be SUPPORT_AGENT, SUPERVISOR, SUPPORT_MANAGER, or ORG_ADMIN"
        )
        private String roleCode;

        private UUID teamId;
        private List<UUID> departmentIds;

        @Size(max = 120)
        private String supportedLanguages;

        @Min(1) @Max(50)
        private Integer maxConcurrentTickets;

        @Min(1) @Max(20)
        private Integer maxConcurrentConversations;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateAgentLifecycleStatusRequestDto {
        @NotBlank(message = "Status is required")
        @Pattern(
                regexp = "(?i)^(ACTIVE|SUSPENDED|DEACTIVATED)$",
                message = "Status must be ACTIVE, SUSPENDED, or DEACTIVATED"
        )
        private String status;

        @Size(max = 300)
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TenantAgentSummaryDto {
        private UUID userId;
        private UUID organizationId;
        private String employeeCode;
        private String fullName;
        private String email;
        private String phone;
        private String roleCode;
        private String status;
        private UUID teamId;
        private String teamName;
        private String availabilityStatus;
        private boolean online;
        private int activeTicketCount;
        private int maxConcurrentTickets;
        private int activeConversationCount;
        private int maxConcurrentConversations;
        private String supportedLanguages;
        private String lastLoginAtUtc;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TenantAgentDetailDto {
        private UUID userId;
        private UUID organizationId;
        private String employeeCode;
        private String fullName;
        private String email;
        private String phone;
        private String roleCode;
        private String status;
        private UUID teamId;
        private String teamName;
        private List<UUID> teamIds;
        private List<UUID> departmentIds;
        private String availabilityStatus;
        private boolean online;
        private int activeTicketCount;
        private int maxConcurrentTickets;
        private int activeConversationCount;
        private int maxConcurrentConversations;
        private String shiftStartTime;
        private String shiftEndTime;
        private String workingDays;
        private String supportedLanguages;
        private List<String> skills;
        private int usedAgentSeats;
        private int maxAgentSeats;
        private int availableAgentSeats;
        private String invitationStatus;
        private String invitationToken;
        private String invitationUrl;
        private String deactivatedAtUtc;
        private String lastLoginAtUtc;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SeatQuotaSummaryDto {
        private int activeAgents;
        private int pendingInvitations;
        private int usedSeats;
        private int maxAgentSeats;
        private int availableSeats;
        private String planCode;
    }
}
