package com.supportplatform.core.modules.platformops.service;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.global.security.JwtTokenProvider;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.dto.response.AuthSessionResponseDto;
import com.supportplatform.core.modules.iam.service.AuthService.IssuedAuthSession;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.AcceptInviteRequestDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.InvitationPreviewDto;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantAdminInvitationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantAdminInvitationRepository;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.service.TenantRbacService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Handles creation, inspection, and acceptance of Tenant Admin onboarding invitations.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantAdminInvitationService {

    private static final long INVITE_VALIDITY_HOURS = 72L;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final TenantAdminInvitationRepository invitationRepository;
    private final OrganizationRepository organizationRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final TenantUserRepository tenantUserRepository;
    private final TenantRbacService tenantRbacService;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    public record IssuedInvitation(TenantAdminInvitationEntity entity, String rawToken) {}

    @Transactional
    public IssuedInvitation createOrReplaceInvitation(
            OrganizationEntity org,
            String adminEmail,
            String adminFullName,
            String adminPhone,
            UUID invitedByUserId) {
        return createOrReplaceInvitation(org, adminEmail, adminFullName, adminPhone, "ORG_ADMIN", invitedByUserId);
    }

    @Transactional
    public IssuedInvitation createOrReplaceInvitation(
            OrganizationEntity org,
            String inviteEmail,
            String inviteFullName,
            String invitePhone,
            String roleCode,
            UUID invitedByUserId) {
        String normalizedEmail = inviteEmail.trim().toLowerCase();
        String normalizedRole = (roleCode != null && !roleCode.isBlank()) ? roleCode.trim().toUpperCase() : "ORG_ADMIN";
        Instant now = Instant.now();

        List<TenantAdminInvitationEntity> existingPending = invitationRepository
                .findByOrganizationIdAndEmailIgnoreCaseAndStatusIgnoreCase(org.getId(), normalizedEmail, "PENDING");
        for (TenantAdminInvitationEntity prev : existingPending) {
            prev.setStatus("REVOKED");
            invitationRepository.save(prev);
        }

        String rawToken = generateRawToken();
        TenantAdminInvitationEntity entity = invitationRepository.save(TenantAdminInvitationEntity.builder()
                .id(UUID.randomUUID())
                .organizationId(org.getId())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .email(normalizedEmail)
                .fullName(inviteFullName.trim())
                .phone(invitePhone != null ? invitePhone.trim() : null)
                .roleCode(normalizedRole)
                .tokenHash(sha256Hex(rawToken))
                .status("PENDING")
                .expiresAt(now.plus(INVITE_VALIDITY_HOURS, ChronoUnit.HOURS))
                .invitedByUserId(invitedByUserId)
                .build());

        log.info("Issued Tenant member invitation: orgId={}, tenantKey={}, email={}, role={}",
                org.getId(), org.getTenantKey(), normalizedEmail, normalizedRole);
        return new IssuedInvitation(entity, rawToken);
    }

    @Transactional(readOnly = true)
    public InvitationPreviewDto previewInvitation(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException("Invitation token is required.", HttpStatus.BAD_REQUEST);
        }
        TenantAdminInvitationEntity inv = invitationRepository.findByTokenHash(sha256Hex(rawToken.trim()))
                .orElseThrow(() -> new ApiException("Invitation token not found.", HttpStatus.NOT_FOUND));
        OrganizationEntity org = organizationRepository.findById(inv.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));

        boolean expired = inv.getExpiresAt().isBefore(Instant.now());
        boolean orgActive = "ACTIVE".equalsIgnoreCase(org.getStatus());
        boolean valid = "PENDING".equalsIgnoreCase(inv.getStatus()) && !expired && orgActive;

        return InvitationPreviewDto.builder()
                .organizationId(org.getId())
                .organizationName(org.getName())
                .tenantKey(org.getTenantKey())
                .email(inv.getEmail())
                .fullName(inv.getFullName())
                .roleCode(inv.getRoleCode())
                .status(expired && "PENDING".equalsIgnoreCase(inv.getStatus()) ? "EXPIRED" : inv.getStatus())
                .valid(valid)
                .expiresAtUtc(inv.getExpiresAt().toString())
                .build();
    }

    public IssuedAuthSession acceptInvitation(AcceptInviteRequestDto req) {
        TenantAdminInvitationEntity inv = invitationRepository.findByTokenHash(sha256Hex(req.getToken().trim()))
                .orElseThrow(() -> new ApiException("Invalid or unrecognized invitation token.", HttpStatus.NOT_FOUND));

        if (!"PENDING".equalsIgnoreCase(inv.getStatus())) {
            throw new ApiException("This invitation has already been " + inv.getStatus().toLowerCase() + ".", HttpStatus.CONFLICT);
        }
        if (inv.getExpiresAt().isBefore(Instant.now())) {
            transactionTemplate.executeWithoutResult(tx -> {
                inv.setStatus("EXPIRED");
                invitationRepository.save(inv);
            });
            throw new ApiException("This invitation link has expired. Ask a Platform Admin to resend it.", HttpStatus.GONE);
        }

        OrganizationEntity org = organizationRepository.findById(inv.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equalsIgnoreCase(org.getStatus())) {
            throw new ApiException(
                    "Organization '" + org.getName() + "' cannot accept invitations while status is " + org.getStatus() + ".",
                    HttpStatus.FORBIDDEN);
        }

        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId())
                .orElseThrow(() -> new ApiException("Organization subscription not found.", HttpStatus.NOT_FOUND));

        String resolvedName = (req.getFullName() != null && !req.getFullName().isBlank())
                ? req.getFullName().trim()
                : inv.getFullName();

        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            return transactionTemplate.execute(tx -> {
                TenantUserEntity user = tenantUserRepository.findByEmailIgnoreCase(inv.getEmail())
                        .orElseGet(() -> TenantUserEntity.builder()
                                .id(UUID.randomUUID())
                                .email(inv.getEmail().toLowerCase())
                                .roleCode(inv.getRoleCode())
                                .phone(inv.getPhone())
                                .build());

                user.setFullName(resolvedName);
                user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
                user.setStatus("ACTIVE");
                user.setLastLoginAt(Instant.now());
                TenantUserEntity savedUser = tenantUserRepository.saveAndFlush(user);

                inv.setStatus("ACCEPTED");
                inv.setAcceptedAt(Instant.now());
                invitationRepository.save(inv);

                jdbcTemplate.update(
                        "INSERT INTO \"" + org.getTenantSchema() + "\".audit_logs (id, actor_id, actor_role, action_type, target_resource, outcome, trace_id, details) " +
                                "VALUES (?, ?, ?, 'TENANT_ADMIN_INVITE_ACCEPTED', ?, 'SUCCEEDED', ?, ?)",
                        UUID.randomUUID(),
                        savedUser.getId().toString(),
                        savedUser.getRoleCode(),
                        "user:" + savedUser.getEmail(),
                        MDC.get("traceId"),
                        "Initial tenant admin activated account via platform invitation.");

                List<String> entitlements = Arrays.stream(sub.getEntitlements().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isBlank())
                        .toList();
                List<String> functionalities = tenantRbacService.computeEffectiveFunctionalities(savedUser.getId(), savedUser.getRoleCode());

                AuthenticatedUserPrincipal principal = AuthenticatedUserPrincipal.builder()
                        .userId(savedUser.getId())
                        .userScope("TENANT")
                        .organizationId(org.getId())
                        .tenantKey(org.getTenantKey())
                        .tenantSchema(org.getTenantSchema())
                        .email(savedUser.getEmail())
                        .fullName(savedUser.getFullName())
                        .roles(List.of(savedUser.getRoleCode()))
                        .functionalities(functionalities)
                        .entitlements(entitlements)
                        .build();

                String accessToken = jwtTokenProvider.generateAccessToken(principal);
                String refreshToken = refreshTokenService.issueNewFamilyToken(principal);

                AuthSessionResponseDto sessionDto = AuthSessionResponseDto.builder()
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
                        .functionalities(functionalities)
                        .entitlements(entitlements)
                        .issuedAtUtc(Instant.now().toString())
                        .build();

                return new IssuedAuthSession(
                        sessionDto,
                        accessToken,
                        jwtTokenProvider.getAccessTokenValiditySeconds(),
                        refreshToken,
                        refreshTokenService.getRefreshTokenValiditySeconds());
            });
        } finally {
            TenantContextHolder.clear();
        }
    }

    private String generateRawToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
