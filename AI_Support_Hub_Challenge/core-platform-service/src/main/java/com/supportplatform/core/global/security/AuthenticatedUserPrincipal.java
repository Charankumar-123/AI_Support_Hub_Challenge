package com.supportplatform.core.global.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
@AllArgsConstructor
public class AuthenticatedUserPrincipal {
    private final UUID userId;
    private final String userScope; // "PLATFORM" or "TENANT"
    private final UUID organizationId; // null for PLATFORM scope
    private final String tenantKey; // null for PLATFORM scope
    private final String tenantSchema; // "public" for PLATFORM, "tenant_<key>" for TENANT
    private final String email;
    private final String fullName;
    private final List<String> roles;
    private final List<String> functionalities;
    private final List<String> entitlements;
}
