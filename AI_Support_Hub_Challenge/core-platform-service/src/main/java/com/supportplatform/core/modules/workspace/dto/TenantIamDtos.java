package com.supportplatform.core.modules.workspace.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

public class TenantIamDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TenantRbacCatalogDto {
        private int activeStaffCount;
        private int maxAgentSeats;
        private List<RoleMatrixItemDto> roles;
        private List<FunctionalityItemDto> functionalities;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RoleMatrixItemDto {
        private String roleCode;
        private String displayName;
        private String description;
        private List<String> defaultFunctionalities;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FunctionalityItemDto {
        private String code;
        private String moduleName;
        private String displayName;
        private String description;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TenantUserSummaryDto {
        private UUID id;
        private String fullName;
        private String email;
        private String phone;
        private String roleCode;
        private String status;
        private int effectiveFunctionalityCount;
        private int customOverrideCount;
        private List<String> departmentNames;
        private String lastLoginAtUtc;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TenantUserDetailDto {
        private UUID id;
        private String fullName;
        private String email;
        private String phone;
        private String roleCode;
        private String status;
        private List<UUID> departmentIds;
        private List<String> roleDefaultFunctionalities;
        private List<String> grantedFunctionalities;
        private List<String> revokedFunctionalities;
        private List<String> effectiveFunctionalities;
        private String lastLoginAtUtc;
        private String createdAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateTenantUserRequestDto {
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 120)
        private String fullName;

        @NotBlank(message = "Work email is required")
        @Email(message = "Valid email address is required")
        private String email;

        private String phone;

        @NotBlank(message = "Initial password is required")
        @Size(min = 8, max = 100)
        private String password;

        @NotBlank(message = "Role code is required")
        private String roleCode;

        private List<UUID> departmentIds;
        private List<String> grantedFunctionalities;
        private List<String> revokedFunctionalities;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateTenantUserAccessRequestDto {
        @NotBlank(message = "Role code is required")
        private String roleCode;

        @NotBlank(message = "Status is required (ACTIVE or SUSPENDED)")
        private String status;

        private List<UUID> departmentIds;
        private List<String> grantedFunctionalities;
        private List<String> revokedFunctionalities;
    }
}
