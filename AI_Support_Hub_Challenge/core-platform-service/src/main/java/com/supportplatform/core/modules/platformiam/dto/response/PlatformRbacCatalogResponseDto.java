package com.supportplatform.core.modules.platformiam.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformRbacCatalogResponseDto {
    private List<RoleMatrixItemDto> roles;
    private List<FunctionalityItemDto> functionalities;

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
}
