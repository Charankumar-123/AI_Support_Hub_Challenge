package com.supportplatform.core.modules.iam.service;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.global.security.JwtTokenProvider;
import com.supportplatform.core.global.util.TenantIdentifierValidator;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.dto.request.PlatformLoginRequestDto;
import com.supportplatform.core.modules.iam.dto.request.TenantLoginRequestDto;
import com.supportplatform.core.modules.iam.dto.response.AuthSessionResponseDto;
import com.supportplatform.core.modules.iam.entity.RefreshTokenEntity;
import com.supportplatform.core.modules.platformiam.entity.PlatformUserEntity;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserRepository;
import com.supportplatform.core.modules.platformiam.service.PlatformRbacService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.service.TenantRbacService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Single-Responsibility Authentication & Session Service for Platform Control Plane and Tenant Data Plane.
 * Keeps HTTP cookie/servlet transport strictly in AuthController.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final OrganizationRepository organizationRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PlatformUserRepository platformUserRepository;
    private final PlatformRbacService platformRbacService;
    private final TenantUserRepository tenantUserRepository;
    private final TenantRbacService tenantRbacService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    public record IssuedAuthSession(
            AuthSessionResponseDto sessionDto,
            String accessToken,
            long accessTokenValiditySeconds,
            String refreshToken,
            long refreshTokenValiditySeconds
    ) {}

    private static final int MAX_FAILED_LOGIN_ATTEMPTS = 5;
    private static final long ACCOUNT_LOCKOUT_MINUTES = 15L;

    public IssuedAuthSession platformLogin(PlatformLoginRequestDto request) {
        PlatformUserEntity user = platformUserRepository.findByEmailIgnoreCase(request.getEmail().trim())
                .orElseThrow(() -> new ApiException("Invalid email or password.", HttpStatus.UNAUTHORIZED));

        if (!"ACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Platform account is currently '" + user.getStatus() + "'.", HttpStatus.FORBIDDEN);
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            throw new ApiException("Account temporarily locked due to repeated failed login attempts. Try again later.", HttpStatus.LOCKED);
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            int attempts = (user.getFailedLoginAttempts() != null ? user.getFailedLoginAttempts() : 0) + 1;
            user.setFailedLoginAttempts(attempts);
            if (attempts >= MAX_FAILED_LOGIN_ATTEMPTS) {
                user.setLockedUntil(Instant.now().plus(ACCOUNT_LOCKOUT_MINUTES, java.time.temporal.ChronoUnit.MINUTES));
            }
            platformUserRepository.save(user);
            throw new ApiException("Invalid email or password.", HttpStatus.UNAUTHORIZED);
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        platformUserRepository.save(user);

        AuthenticatedUserPrincipal principal = buildPlatformPrincipal(user);
        String accessToken = jwtTokenProvider.generateAccessToken(principal);
        String refreshToken = refreshTokenService.issueNewFamilyToken(principal);
        return new IssuedAuthSession(
                toPlatformSessionDto(principal),
                accessToken,
                jwtTokenProvider.getAccessTokenValiditySeconds(),
                refreshToken,
                refreshTokenService.getRefreshTokenValiditySeconds());
    }

    public IssuedAuthSession tenantLogin(TenantLoginRequestDto request) {
        String normalizedKey = TenantIdentifierValidator.normalizeAndValidateTenantKey(request.getTenantKey());
        OrganizationEntity org = organizationRepository.findByTenantKey(normalizedKey)
                .orElseThrow(() -> new ApiException("Organization '" + normalizedKey + "' not found.", HttpStatus.NOT_FOUND));

        if (!"ACTIVE".equals(org.getStatus())) {
            throw new ApiException("Organization workspace is currently in '" + org.getStatus() + "' state.", HttpStatus.CONFLICT);
        }

        AuthenticatedUserPrincipal principal;
        try {
            TenantContextHolder.setTenantSchema(org.getTenantSchema());
            TenantUserEntity user = tenantUserRepository.findByEmailIgnoreCase(request.getEmail().trim())
                    .orElseThrow(() -> new ApiException("Invalid email or password.", HttpStatus.UNAUTHORIZED));

            if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
                throw new ApiException("Account temporarily locked due to repeated failed login attempts. Try again later.", HttpStatus.LOCKED);
            }
            if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
                int attempts = (user.getFailedLoginAttempts() != null ? user.getFailedLoginAttempts() : 0) + 1;
                user.setFailedLoginAttempts(attempts);
                if (attempts >= MAX_FAILED_LOGIN_ATTEMPTS) {
                    user.setLockedUntil(Instant.now().plus(ACCOUNT_LOCKOUT_MINUTES, java.time.temporal.ChronoUnit.MINUTES));
                }
                tenantUserRepository.save(user);
                throw new ApiException("Invalid email or password.", HttpStatus.UNAUTHORIZED);
            }
            if (!"ACTIVE".equalsIgnoreCase(user.getStatus())) {
                throw new ApiException("User account is not active (" + user.getStatus() + ").", HttpStatus.FORBIDDEN);
            }

            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            user.setLastLoginAt(Instant.now());
            tenantUserRepository.save(user);
            principal = buildTenantPrincipal(user, org);
        } finally {
            TenantContextHolder.clear();
        }

        String accessToken = jwtTokenProvider.generateAccessToken(principal);
        String refreshToken = refreshTokenService.issueNewFamilyToken(principal);
        return new IssuedAuthSession(
                toTenantSessionDto(principal, org),
                accessToken,
                jwtTokenProvider.getAccessTokenValiditySeconds(),
                refreshToken,
                refreshTokenService.getRefreshTokenValiditySeconds());
    }

    public IssuedAuthSession refreshSession(String rawRefreshToken) {
        RefreshTokenService.RotatedRefreshToken rotated = refreshTokenService.rotateToken(rawRefreshToken);
        RefreshTokenEntity tokenEntity = rotated.entity();
        AuthenticatedUserPrincipal principal;
        AuthSessionResponseDto dto;

        if ("PLATFORM".equalsIgnoreCase(tokenEntity.getUserScope())) {
            PlatformUserEntity user = platformUserRepository.findById(tokenEntity.getUserId())
                    .orElseThrow(() -> new ApiException("Platform user not found.", HttpStatus.UNAUTHORIZED));
            if (!"ACTIVE".equalsIgnoreCase(user.getStatus())) {
                throw new ApiException("Platform account is suspended.", HttpStatus.UNAUTHORIZED);
            }
            principal = buildPlatformPrincipal(user);
            dto = toPlatformSessionDto(principal);
        } else {
            OrganizationEntity org = organizationRepository.findById(tokenEntity.getOrganizationId())
                    .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.UNAUTHORIZED));
            if (!"ACTIVE".equalsIgnoreCase(org.getStatus())) {
                throw new ApiException("Organization workspace is suspended.", HttpStatus.UNAUTHORIZED);
            }
            try {
                TenantContextHolder.setTenantSchema(org.getTenantSchema());
                TenantUserEntity user = tenantUserRepository.findById(tokenEntity.getUserId())
                        .filter(u -> "ACTIVE".equalsIgnoreCase(u.getStatus()))
                        .orElseThrow(() -> new ApiException("Tenant user account is inactive.", HttpStatus.UNAUTHORIZED));
                principal = buildTenantPrincipal(user, org);
                dto = toTenantSessionDto(principal, org);
            } finally {
                TenantContextHolder.clear();
            }
        }

        String newAccessToken = jwtTokenProvider.generateAccessToken(principal);
        return new IssuedAuthSession(
                dto,
                newAccessToken,
                jwtTokenProvider.getAccessTokenValiditySeconds(),
                rotated.newRawToken(),
                refreshTokenService.getRefreshTokenValiditySeconds());
    }

    public void logout(String rawRefreshToken) {
        refreshTokenService.revokeTokenIfPresent(rawRefreshToken);
    }

    public AuthSessionResponseDto getCurrentSession(AuthenticatedUserPrincipal principal) {
        if ("PLATFORM".equalsIgnoreCase(principal.getUserScope())) {
            PlatformUserEntity user = platformUserRepository.findById(principal.getUserId())
                    .orElseThrow(() -> new ApiException("Platform user not found.", HttpStatus.UNAUTHORIZED));
            return toPlatformSessionDto(buildPlatformPrincipal(user));
        }

        OrganizationEntity org = organizationRepository.findById(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equalsIgnoreCase(org.getStatus())) {
            throw new ApiException(
                    "Organization '" + org.getName() + "' is currently " + org.getStatus() + ".",
                    HttpStatus.FORBIDDEN);
        }
        String roleCode = principal.getRoles() != null && !principal.getRoles().isEmpty()
                ? principal.getRoles().get(0) : "SUPPORT_AGENT";
        // TenantContextHolder is already set to org.getTenantSchema() by JwtAuthenticationFilter
        List<String> liveTenantFuncs = tenantRbacService.computeEffectiveFunctionalities(principal.getUserId(), roleCode);
        AuthenticatedUserPrincipal liveTenantPrincipal = AuthenticatedUserPrincipal.builder()
                .userId(principal.getUserId())
                .userScope("TENANT")
                .organizationId(org.getId())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .email(principal.getEmail())
                .fullName(principal.getFullName())
                .roles(principal.getRoles())
                .functionalities(liveTenantFuncs)
                .entitlements(principal.getEntitlements())
                .build();
        return toTenantSessionDto(liveTenantPrincipal, org);
    }

    private AuthenticatedUserPrincipal buildPlatformPrincipal(PlatformUserEntity user) {
        List<String> effectiveFunctionalities = platformRbacService.computeEffectiveFunctionalities(user.getId(), user.getRoleCode());
        return AuthenticatedUserPrincipal.builder()
                .userId(user.getId())
                .userScope("PLATFORM")
                .tenantSchema("public")
                .email(user.getEmail())
                .fullName(user.getFullName())
                .roles(List.of(user.getRoleCode()))
                .functionalities(effectiveFunctionalities)
                .entitlements(List.of())
                .build();
    }

    private AuthenticatedUserPrincipal buildTenantPrincipal(TenantUserEntity user, OrganizationEntity org) {
        SubscriptionEntity subscription = subscriptionRepository.findByOrganizationId(org.getId()).orElseThrow();
        List<String> entitlements = Arrays.stream(subscription.getEntitlements().split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        List<String> effectiveFunctionalities = tenantRbacService.computeEffectiveFunctionalities(user.getId(), user.getRoleCode());
        return AuthenticatedUserPrincipal.builder()
                .userId(user.getId())
                .userScope("TENANT")
                .organizationId(org.getId())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .roles(List.of(user.getRoleCode()))
                .functionalities(effectiveFunctionalities)
                .entitlements(entitlements)
                .build();
    }

    private AuthSessionResponseDto toPlatformSessionDto(AuthenticatedUserPrincipal principal) {
        return AuthSessionResponseDto.builder()
                .userScope("PLATFORM")
                .userId(principal.getUserId())
                .email(principal.getEmail())
                .fullName(principal.getFullName())
                .roles(principal.getRoles())
                .functionalities(principal.getFunctionalities())
                .entitlements(List.of())
                .issuedAtUtc(Instant.now().toString())
                .build();
    }

    private AuthSessionResponseDto toTenantSessionDto(AuthenticatedUserPrincipal principal, OrganizationEntity org) {
        return AuthSessionResponseDto.builder()
                .userScope("TENANT")
                .userId(principal.getUserId())
                .organizationId(org.getId())
                .organizationName(org.getName())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .industryType(org.getIndustryType())
                .email(principal.getEmail())
                .fullName(principal.getFullName())
                .roles(principal.getRoles())
                .functionalities(principal.getFunctionalities() != null ? principal.getFunctionalities() : List.of())
                .entitlements(principal.getEntitlements())
                .issuedAtUtc(Instant.now().toString())
                .build();
    }
}
