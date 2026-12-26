package com.supportplatform.core.modules.workspace.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

public class SupportOrgConfigDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrgProfileDto {
        private UUID organizationId;
        private String name;
        private String tenantKey;
        private String tenantSchema;
        private String industryType;
        private String defaultTimezone;
        private String defaultLanguage;
        private String status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateOrgProfileRequestDto {
        @NotBlank
        private String name;
        @NotBlank
        private String defaultTimezone;
        @NotBlank
        private String defaultLanguage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentDto {
        private UUID id;
        private String code;
        private String name;
        private String description;
        private Boolean isDefault;
        private int teamCount;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpsertDepartmentRequestDto {
        @NotBlank
        private String code;
        @NotBlank
        private String name;
        private String description;
        private Boolean isDefault;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupportTeamDto {
        private UUID id;
        private UUID departmentId;
        private String departmentName;
        private String name;
        private String routingStrategy; // ROUND_ROBIN, LEAST_LOADED, SKILL_MATCH
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateSupportTeamRequestDto {
        @NotNull
        private UUID departmentId;
        @NotBlank
        private String name;
        @NotBlank
        private String routingStrategy;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SlaPolicyDto {
        private UUID id;
        private String priority;
        private Integer firstResponseMinutes;
        private Integer resolutionMinutes;
        private Boolean pauseOnWaitingCustomer;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateSlaPolicyRequestDto {
        @NotNull
        @Min(1)
        private Integer firstResponseMinutes;
        @NotNull
        @Min(5)
        private Integer resolutionMinutes;
        private Boolean pauseOnWaitingCustomer;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BusinessHoursDto {
        private UUID id;
        private String name;
        private String timezone;
        private String workingDays;
        private String openTime;
        private String closeTime;
        private Boolean is24x7;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChannelConfigDto {
        private String channelType;
        private String displayName;
        private Boolean isEnabled;
        private String providerName;
        private String endpointAddress;
        private String externalAccountId;
        private String welcomeMessage;
        private boolean hasEncryptedCredentials;
        private String credentialsHint;
        private String allowedDomains;
        private String lastTestedAtUtc;
        private String lastTestStatus;
        private String lastTestMessage;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateChannelConfigRequestDto {
        @NotBlank
        private String displayName;
        @NotNull
        private Boolean isEnabled;
        @NotBlank
        private String providerName;
        private String endpointAddress;
        private String externalAccountId;
        @NotBlank
        private String welcomeMessage;
        private String apiCredential;
        private String allowedDomains;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChannelTestResultDto {
        private String channelType;
        private String status;
        private String message;
        private String testedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RetentionPolicyDto {
        @NotNull
        @Min(7)
        private Integer ticketRetentionDays;
        @NotNull
        @Min(30)
        private Integer auditLogRetentionDays;
        @NotNull
        @Min(7)
        private Integer attachmentRetentionDays;
        @NotNull
        private Boolean piiMaskingEnabled;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AuditLogSummaryDto {
        private UUID id;
        private String actorId;
        private String actorRole;
        private String actionType;
        private String targetResource;
        private String outcome;
        private String traceId;
        private String details;
        private String createdAtUtc;
    }
}
