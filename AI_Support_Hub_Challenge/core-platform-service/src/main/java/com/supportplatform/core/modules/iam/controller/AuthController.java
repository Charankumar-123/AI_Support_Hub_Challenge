package com.supportplatform.core.modules.iam.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthCookieService;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.iam.dto.request.PlatformLoginRequestDto;
import com.supportplatform.core.modules.iam.dto.request.TenantLoginRequestDto;
import com.supportplatform.core.modules.iam.dto.response.AuthSessionResponseDto;
import com.supportplatform.core.modules.iam.service.AuthService;
import com.supportplatform.core.modules.iam.service.AuthService.IssuedAuthSession;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.AcceptInviteRequestDto;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AuthCookieService authCookieService;
    private final TenantAdminInvitationService invitationService;

    @PostMapping("/platform/login")
    public ResponseEntity<APIResponse<AuthSessionResponseDto>> platformLogin(
            @Valid @RequestBody PlatformLoginRequestDto request,
            HttpServletResponse httpResponse) {
        IssuedAuthSession issued = authService.platformLogin(request);
        attachCookies(httpResponse, issued);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Platform control plane login successful.", HttpStatus.OK, issued.sessionDto())));
    }

    @PostMapping("/login")
    public ResponseEntity<APIResponse<AuthSessionResponseDto>> tenantLogin(
            @Valid @RequestBody TenantLoginRequestDto request,
            HttpServletResponse httpResponse) {
        IssuedAuthSession issued = authService.tenantLogin(request);
        attachCookies(httpResponse, issued);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Logged in successfully.", HttpStatus.OK, issued.sessionDto())));
    }

    @PostMapping("/accept-invite")
    public ResponseEntity<APIResponse<AuthSessionResponseDto>> acceptTenantAdminInvite(
            @Valid @RequestBody AcceptInviteRequestDto request,
            HttpServletResponse httpResponse) {
        IssuedAuthSession issued = invitationService.acceptInvitation(request);
        attachCookies(httpResponse, issued);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Tenant Admin invitation accepted and workspace activated.", HttpStatus.OK, issued.sessionDto())));
    }

    @PostMapping("/refresh")
    public ResponseEntity<APIResponse<AuthSessionResponseDto>> refreshSession(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String rawRefreshToken = authCookieService.extractCookieValue(httpRequest, AuthCookieService.REFRESH_TOKEN_COOKIE);
        try {
            IssuedAuthSession issued = authService.refreshSession(rawRefreshToken);
            attachCookies(httpResponse, issued);
            return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                    "Session refreshed.", HttpStatus.OK, issued.sessionDto())));
        } catch (ApiException ex) {
            authCookieService.clearAuthCookies(httpResponse);
            throw ex;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<APIResponse<Map<String, Object>>> logout(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String rawRefreshToken = authCookieService.extractCookieValue(httpRequest, AuthCookieService.REFRESH_TOKEN_COOKIE);
        authService.logout(rawRefreshToken);
        authCookieService.clearAuthCookies(httpResponse);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Signed out successfully.", HttpStatus.OK, Map.of("signedOut", true))));
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<APIResponse<AuthSessionResponseDto>> getCurrentSession(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        AuthSessionResponseDto session = authService.getCurrentSession(principal);
        String msg = "PLATFORM".equalsIgnoreCase(principal.getUserScope())
                ? "Platform session verified."
                : "Tenant session verified.";
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(msg, HttpStatus.OK, session)));
    }

    private void attachCookies(HttpServletResponse httpResponse, IssuedAuthSession issued) {
        authCookieService.attachAuthCookies(
                httpResponse,
                issued.accessToken(),
                issued.accessTokenValiditySeconds(),
                issued.refreshToken(),
                issued.refreshTokenValiditySeconds());
    }
}
