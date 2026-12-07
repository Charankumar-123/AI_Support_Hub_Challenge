package com.supportplatform.core.modules.platformops.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

public class PlatformOpsDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlatformOverviewDto {
        private long totalTenants;
        private long activeTenants;
        private long suspendedTenants;
        private long totalRegistrations;
        private long pendingOrFailedSagas;
        private long totalPlatformUsers;
        private List<ServiceHealthItemDto> discoveredServices;
        private String checkedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ServiceHealthItemDto {
        private String serviceId;
        private int instanceCount;
        private String status;
        private List<String> endpoints;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TenantSummaryDto {
        private UUID id;
        private String name;
        private String tenantKey;
        private String tenantSchema;
        private String industryType;
        private String status;
        private String isolationMode;
        private String defaultTimezone;
        private String planCode;
        private String billingCycle;
        private java.math.BigDecimal availableCredits;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SagaSummaryDto {
        private UUID id;
        private UUID registrationId;
        private UUID organizationId;
        private String tenantSchema;
        private String sagaStatus;
        private String currentStep;
        private Boolean paymentAndWalletCommitted;
        private Boolean coreSchemaReady;
        private Boolean aiSchemaReady;
        private Boolean integrationSchemaReady;
        private Integer retryCount;
        private String lastError;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OnboardingRegistrationSummaryDto {
        private UUID id;
        private String organizationName;
        private String tenantKey;
        private String industryType;
        private String adminEmail;
        private String planCode;
        private String billingCycle;
        private String creditPackCode;
        private Long expectedAmountPaise;
        private Long expectedTotalCredits;
        private String status;
        private String createdAtUtc;
    }
}
