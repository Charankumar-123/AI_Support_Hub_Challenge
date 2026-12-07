package com.supportplatform.grpc.provisioning;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RollbackTenantSchemaResponse {
    private boolean rolledBack;
    private String tenantSchema;
    private String serviceName;
    private String message;
}
