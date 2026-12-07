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
public class PlatformUserSummaryResponseDto {
    private UUID id;
    private String fullName;
    private String email;
    private String roleCode;
    private String status;
    private int effectiveFunctionalityCount;
    private int customOverrideCount;
    private String lastLoginAtUtc;
    private String createdAtUtc;
}
