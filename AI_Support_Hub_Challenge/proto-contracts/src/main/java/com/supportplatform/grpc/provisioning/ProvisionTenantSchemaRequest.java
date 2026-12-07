package com.supportplatform.grpc.provisioning;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProvisionTenantSchemaRequest {
    private String organizationId;
    private String tenantKey;
    private String tenantSchema;
    private String organizationName;
    private String industryType;
    private String defaultTimezone;
    private String defaultLanguage;
    private String traceId;
}
