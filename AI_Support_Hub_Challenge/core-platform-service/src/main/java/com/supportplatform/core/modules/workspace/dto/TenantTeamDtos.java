package com.supportplatform.core.modules.workspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

public class TenantTeamDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpsertTeamRequestDto {
        @NotNull(message = "departmentId is required")
        private UUID departmentId;

        @NotBlank(message = "Team name is required")
        @Size(min = 2, max = 120)
        private String name;

        @NotBlank(message = "Routing strategy is required")
        @Pattern(
                regexp = "(?i)^(MANUAL|ROUND_ROBIN|LEAST_LOADED|SKILL_BASED|SKILL_MATCH|PRIORITY_BASED)$",
                message = "Routing strategy must be MANUAL, ROUND_ROBIN, LEAST_LOADED, SKILL_BASED, or PRIORITY_BASED"
        )
        private String routingStrategy;

        private UUID supervisorId;

        @Size(max = 255)
        private String description;

        @Size(max = 300)
        private String categoryCodes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TeamMemberRequestDto {
        @NotNull(message = "agentId is required")
        private UUID agentId;

        private Boolean isLead;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TeamMemberSummaryDto {
        private UUID agentId;
        private String employeeCode;
        private String fullName;
        private String email;
        private String roleCode;
        private String availabilityStatus;
        private boolean online;
        private boolean isLead;
        private int activeTicketCount;
        private int maxConcurrentTickets;
        private String joinedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TenantTeamDetailDto {
        private UUID id;
        private UUID organizationId;
        private UUID departmentId;
        private String departmentName;
        private String name;
        private String description;
        private String routingStrategy;
        private String categoryCodes;
        private UUID supervisorId;
        private String supervisorName;
        private int memberCount;
        private int availableMemberCount;
        private int openQueueTickets;
        private List<TeamMemberSummaryDto> members;
        private String createdAtUtc;
    }
}
