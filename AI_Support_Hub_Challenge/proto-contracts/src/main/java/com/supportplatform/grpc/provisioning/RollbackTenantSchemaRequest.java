package com.supportplatform.grpc.provisioning;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RollbackTenantSchemaRequest {
    private String organizationId;
    private String tenantKey;
    private String tenantSchema;
    private String reason;
    private String traceId;
}
