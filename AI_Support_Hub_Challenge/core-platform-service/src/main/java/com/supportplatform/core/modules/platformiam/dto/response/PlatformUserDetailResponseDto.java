package com.supportplatform.core.modules.platformiam.dto.response;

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
public class PlatformUserDetailResponseDto {
    private UUID id;
    private String fullName;
    private String email;
    private String phone;
    private String roleCode;
    private String status;
    private List<String> roleDefaultFunctionalities;
    private List<String> grantedFunctionalities;
    private List<String> revokedFunctionalities;
    private List<String> effectiveFunctionalities;
    private String lastLoginAtUtc;
    private String createdAtUtc;
}
