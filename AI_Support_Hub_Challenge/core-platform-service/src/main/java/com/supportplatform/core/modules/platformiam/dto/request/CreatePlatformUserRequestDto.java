package com.supportplatform.core.modules.platformiam.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePlatformUserRequestDto {

    @NotBlank(message = "Full name is required")
    @Size(min = 2, max = 120)
    private String fullName;

    @NotBlank(message = "Work email is required")
    @Email(message = "Valid email address is required")
    private String email;

    private String phone;

    @NotBlank(message = "Initial password is required")
    @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
    private String password;

    @NotBlank(message = "Platform role code is required")
    private String roleCode;

    private List<String> grantedFunctionalities;
    private List<String> revokedFunctionalities;
}
