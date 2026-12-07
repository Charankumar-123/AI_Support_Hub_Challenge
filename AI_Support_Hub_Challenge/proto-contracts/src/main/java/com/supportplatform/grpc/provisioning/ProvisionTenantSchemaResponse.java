package com.supportplatform.grpc.provisioning;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProvisionTenantSchemaResponse {
    private boolean success;
    private String tenantSchema;
    private String serviceName;
    private int appliedMigrations;
    private int seededRecords;
    private String message;
    private String provisionedAtUtc;
}
