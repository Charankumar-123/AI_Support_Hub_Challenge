package com.supportplatform.integration.global.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantJwtPrincipal {
    private UUID userId;
    private String userScope;
    private UUID organizationId;
    private String tenantKey;
    private String tenantSchema;
    private String email;
    private String fullName;
    private List<String> roles;
    private List<String> functionalities;
}
