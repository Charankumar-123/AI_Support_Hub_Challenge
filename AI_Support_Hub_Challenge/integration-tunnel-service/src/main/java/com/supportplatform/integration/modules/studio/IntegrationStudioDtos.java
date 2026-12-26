package com.supportplatform.integration.modules.studio;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public class IntegrationStudioDtos {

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
    public static class IntegrationSummaryDto {
        private UUID id;
        private String name;
        private String integrationType; // EMBEDDED_SDK, REST_OPENAPI, OUTBOUND_CONNECTOR, MCP
        private String authStrategy;
        private String transportMode;
        private String sdkKeyId;
        private String healthStatus;
        private String baseUrl;
        private int mappingCount;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateIntegrationRequestDto {
        @NotBlank
        private String name;
        @NotBlank
        private String integrationType;
        @NotBlank
        private String authStrategy;
        @NotBlank
        private String transportMode;
        private String baseUrl;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class IntegrationMappingDto {
        private UUID id;
        private UUID integrationId;
        private String toolName;
        private String executionMode;
        private String authStrategy;
        private String endpointOrAction;
        private String httpMethod;
        private String requestTransformTemplate;
        private String responseTransformTemplate;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateMappingRequestDto {
        @NotBlank
        private String toolName;
        @NotBlank
        private String executionMode;
        @NotBlank
        private String authStrategy;
        @NotBlank
        private String endpointOrAction;
        private String httpMethod;
        private String requestTransformTemplate;
        private String responseTransformTemplate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConnectorSummaryDto {
        private UUID id;
        private UUID integrationId;
        private String connectorName;
        private String transportProtocol;
        private String status;
        private String secretReference;
        private String lastHeartbeatAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RegisterConnectorRequestDto {
        private UUID integrationId;
        @NotBlank
        private String connectorName;
        @NotBlank
        private String transportProtocol;
        @NotBlank
        private String secretReference; // e.g. vault://secret/erp#api_key or env://OMS_TOKEN
    }
}
