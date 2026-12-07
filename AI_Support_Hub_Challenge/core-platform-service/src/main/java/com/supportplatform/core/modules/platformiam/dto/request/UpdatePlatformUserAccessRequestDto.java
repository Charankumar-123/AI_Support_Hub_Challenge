package com.supportplatform.core.modules.platformiam.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdatePlatformUserAccessRequestDto {

    @NotBlank(message = "Role code is required")
    private String roleCode;

    @NotBlank(message = "Status is required (ACTIVE or SUSPENDED)")
    private String status;

    private List<String> grantedFunctionalities;
    private List<String> revokedFunctionalities;
}
