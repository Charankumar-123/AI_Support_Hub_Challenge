package com.supportplatform.ai.modules.studio;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class AiStudioDtos {

    public static <T> Map<String, Object> ok(String message, int httpStatus, T data) {
        return Map.of(
                "status", "SUCCESS",
                "success", true,
                "message", message,
                "httpStatus", httpStatus,
                "data", data,
                "timestampUtc", Instant.now().toString()
        );
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AiAgentSummaryDto {
        private UUID id;
        private String name;
        private String personaTone;
        private String defaultLanguage;
        private Integer activeVersionNumber;
        private Boolean isActive;
        private AiConfigVersionDto activeConfig;
        private List<AiConfigVersionDto> versions;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AiConfigVersionDto {
        private UUID id;
        private Integer versionNumber;
        private String modelProvider;
        private String modelName;
        private BigDecimal confidenceThreshold;
        private Integer maxClarificationTurns;
        private String systemInstructions;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublishAiConfigVersionRequestDto {
        @NotBlank
        private String agentName;
        @NotBlank
        private String personaTone;
        @NotBlank
        private String defaultLanguage;
        @NotBlank
        private String modelProvider;
        @NotBlank
        private String modelName;
        @NotNull
        @DecimalMin("0.10")
        @DecimalMax("0.99")
        private BigDecimal confidenceThreshold;
        @NotNull
        @Min(1)
        private Integer maxClarificationTurns;
        @NotBlank
        private String systemInstructions;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class KnowledgeDocumentDto {
        private UUID id;
        private String title;
        private String sourceType;
        private String visibilityScope;
        private String status;
        private Integer activeVersion;
        private Integer chunkCount;
        private String originalFilename;
        private String createdAtUtc;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class KnowledgeDocumentVersionDto {
        private UUID id;
        private UUID documentId;
        private Integer versionNumber;
        private String title;
        private String sourceType;
        private String originalFilename;
        private String contentHash;
        private Integer chunkCount;
        private String createdByName;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class KnowledgeChunkDto {
        private UUID id;
        private Integer chunkIndex;
        private String visibilityScope;
        private String sectionHeading;
        private String content;
        private Integer tokenCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateKnowledgeDocRequestDto {
        @NotBlank
        private String title;
        @NotBlank
        private String sourceType; // MARKDOWN, FAQ, POLICY_DOC, URL
        @NotBlank
        private String visibilityScope; // PUBLIC_CUSTOMER, INTERNAL_AGENT_ONLY
        @NotBlank
        private String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateDocumentStatusRequestDto {
        @NotBlank(message = "status is required")
        @Pattern(regexp = "(?i)^(PUBLISHED|ARCHIVED)$", message = "status must be PUBLISHED or ARCHIVED")
        private String status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrganizationToolDto {
        private UUID id;
        private String toolName;
        private String category;
        private String riskLevel;
        private Boolean requiresConfirmation;
        private Boolean isEnabled;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateToolPolicyRequestDto {
        @NotBlank
        private String riskLevel;
        @NotNull
        private Boolean requiresConfirmation;
        @NotNull
        private Boolean isEnabled;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateToolRequestDto {
        @NotBlank
        private String toolName;
        @NotBlank
        private String category;
        @NotBlank
        private String riskLevel;
        private Boolean requiresConfirmation;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolExecutionSummaryDto {
        private UUID id;
        private UUID conversationId;
        private String toolName;
        private String status;
        private Integer latencyMs;
        private String traceId;
        private String createdAtUtc;
    }
}
