package com.supportplatform.core.modules.tenant.service.impl;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.global.security.JwtTokenProvider;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.dto.response.AuthSessionResponseDto;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.tenant.entity.OnboardingRegistrationEntity;
import com.supportplatform.core.modules.tenant.repository.OnboardingRegistrationRepository;
import com.supportplatform.core.modules.tenant.service.OnboardingService.ClaimedSessionResult;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.service.TenantRbacService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Single-Responsibility Collaborator for One-Time Onboarding Session Claim & Auto-Login JWT Issuance.
 */
@Service
@RequiredArgsConstructor
public class OnboardingSessionClaimService {

    private final OnboardingRegistrationRepository registrationRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final TenantRbacService tenantRbacService;
    private final TenantUserRepository tenantUserRepository;
    private final PlatformTransactionManager transactionManager;

    public String generateRawClaimToken() {
        return "claim_" + UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
    }

    public String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 hashing failed", e);
        }
    }

    @Transactional
    public ClaimedSessionResult claimOnboardingSession(UUID registrationId, String rawClaimToken) {
        if (rawClaimToken == null || rawClaimToken.isBlank()) {
            throw new ApiException("Missing onboarding session claim cookie/token.", HttpStatus.UNAUTHORIZED);
        }

        OnboardingRegistrationEntity reg = registrationRepository.findByIdForUpdate(registrationId)
                .orElseThrow(() -> new ApiException("Onboarding registration not found.", HttpStatus.NOT_FOUND));

        if (reg.getSessionClaimedAt() != null) {
            throw new ApiException("This one-time onboarding auto-login token has already been claimed. Please sign in at /login.",
                    HttpStatus.CONFLICT);
        }
        if (!"ACTIVE".equals(reg.getStatus()) || reg.getOrganizationId() == null) {
            throw new ApiException("Organization infrastructure provisioning is not yet in ACTIVE state.",
                    HttpStatus.CONFLICT);
        }

        String providedHash = sha256Hex(rawClaimToken.trim());
        if (!MessageDigest.isEqual(
                reg.getClaimTokenHash().getBytes(StandardCharsets.UTF_8),
                providedHash.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException("Invalid onboarding session claim token.", HttpStatus.UNAUTHORIZED);
        }

        reg.setSessionClaimedAt(Instant.now());
        registrationRepository.save(reg);

        String schema = reg.getTenantSchema();
        SubscriptionEntity subscription = subscriptionRepository.findByOrganizationId(reg.getOrganizationId())
                .orElseThrow();
        List<String> entitlements = Arrays.stream(subscription.getEntitlements().split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        List<String> roles = List.of("ORG_ADMIN");

        // Switch TenantContextHolder in a fresh REQUIRES_NEW transaction so Hibernate connects to tenant_<key>
        UUID userId;
        List<String> effectiveFuncs;
        try {
            TenantContextHolder.setTenantSchema(schema);
            TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
            txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            txTemplate.setReadOnly(true);
            TenantUserEntity adminUser = txTemplate.execute(status ->
                    tenantUserRepository.findByEmailIgnoreCase(reg.getAdminEmail())
                            .orElseThrow(() -> new ApiException("Provisioned ORG_ADMIN user not found.", HttpStatus.INTERNAL_SERVER_ERROR)));
            userId = adminUser.getId();
            effectiveFuncs = txTemplate.execute(status ->
                    tenantRbacService.computeEffectiveFunctionalities(userId, "ORG_ADMIN"));
        } finally {
            TenantContextHolder.clear();
        }

        AuthenticatedUserPrincipal principal = AuthenticatedUserPrincipal.builder()
                .userId(userId)
                .userScope("TENANT")
                .organizationId(reg.getOrganizationId())
                .tenantKey(reg.getTenantKey())
                .tenantSchema(schema)
                .email(reg.getAdminEmail())
                .fullName(reg.getAdminFullName())
                .roles(roles)
                .functionalities(effectiveFuncs)
                .entitlements(entitlements)
                .build();

        String accessToken = jwtTokenProvider.generateAccessToken(principal);
        String refreshToken = refreshTokenService.issueNewFamilyToken(principal);

        AuthSessionResponseDto sessionDto = AuthSessionResponseDto.builder()
                .userScope("TENANT")
                .userId(userId)
                .organizationId(reg.getOrganizationId())
                .organizationName(reg.getOrganizationName())
                .tenantKey(reg.getTenantKey())
                .tenantSchema(schema)
                .industryType(reg.getIndustryType())
                .email(reg.getAdminEmail())
                .fullName(reg.getAdminFullName())
                .roles(roles)
                .functionalities(effectiveFuncs)
                .entitlements(entitlements)
                .issuedAtUtc(Instant.now().toString())
                .build();

        return new ClaimedSessionResult(
                Response.ok(new ApiSuccess<>("Organization admin session established.", HttpStatus.OK, sessionDto)),
                accessToken,
                refreshToken);
    }
}
