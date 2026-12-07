package com.supportplatform.core.modules.iam.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/**
 * Minimal non-sensitive session profile returned to the frontend.
 * Access & Refresh tokens are NEVER returned in JSON bodies for browser sessions;
 * they are transmitted exclusively in HttpOnly cookies.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthSessionResponseDto {
    private String userScope; // "PLATFORM" or "TENANT"
    private UUID userId;
    private UUID organizationId;
    private String organizationName;
    private String tenantKey;
    private String tenantSchema;
    private String industryType;
    private String email;
    private String fullName;
    private List<String> roles;
    private List<String> functionalities;
    private List<String> entitlements;
    private String issuedAtUtc;
}
