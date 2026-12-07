package com.supportplatform.core.modules.iam.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.iam.entity.RefreshTokenEntity;
import com.supportplatform.core.modules.iam.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Zero-Trust Refresh Token Rotation & Replay/Theft Detection Service.
 * Stores only SHA-256 hashes of opaque 256-bit refresh tokens.
 * If an already-revoked token is replayed, revokes the entire token_family_id immediately.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${platform.security.jwt.refresh-token-days:7}")
    private long refreshTokenDays;

    public long getRefreshTokenValiditySeconds() {
        return refreshTokenDays * 86400L;
    }

    @Transactional
    public String issueNewFamilyToken(AuthenticatedUserPrincipal principal) {
        return createTokenInFamily(principal, UUID.randomUUID()).rawToken();
    }

    @Transactional
    public RotatedRefreshToken rotateToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new ApiException("Missing refresh token cookie.", HttpStatus.UNAUTHORIZED);
        }

        String tokenHash = sha256Hex(rawRefreshToken);
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException("Invalid refresh token.", HttpStatus.UNAUTHORIZED));

        Instant now = Instant.now();

        // Theft / Replay Detection: If token was already rotated/revoked, invalidate entire family!
        if (existing.getRevokedAt() != null) {
            int revokedCount = refreshTokenRepository.revokeEntireFamily(existing.getTokenFamilyId(), now);
            log.error("SECURITY_TOKEN_REUSE_DETECTED: Revoked refresh token replayed for userId={}, scope={}, familyId={}. Revoked {} sibling token(s).",
                    existing.getUserId(), existing.getUserScope(), existing.getTokenFamilyId(), revokedCount);
            throw new ApiException("Session security violation detected. Please sign in again.", HttpStatus.UNAUTHORIZED);
        }

        if (existing.getExpiresAt().isBefore(now)) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new ApiException("Refresh token has expired. Please sign in again.", HttpStatus.UNAUTHORIZED);
        }

        String nextRawToken = generateOpaqueToken();
        UUID nextTokenId = UUID.randomUUID();
        RefreshTokenEntity rotated = RefreshTokenEntity.builder()
                .id(nextTokenId)
                .tokenHash(sha256Hex(nextRawToken))
                .tokenFamilyId(existing.getTokenFamilyId())
                .userId(existing.getUserId())
                .userScope(existing.getUserScope())
                .organizationId(existing.getOrganizationId())
                .tenantKey(existing.getTenantKey())
                .tenantSchema(existing.getTenantSchema())
                .email(existing.getEmail())
                .expiresAt(now.plus(refreshTokenDays, ChronoUnit.DAYS))
                .build();

        existing.setRevokedAt(now);
        existing.setReplacedByTokenId(nextTokenId);
        refreshTokenRepository.save(existing);
        refreshTokenRepository.save(rotated);

        return new RotatedRefreshToken(nextRawToken, rotated);
    }

    @Transactional
    public void revokeTokenIfPresent(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(sha256Hex(rawRefreshToken)).ifPresent(entity -> {
            if (entity.getRevokedAt() == null) {
                entity.setRevokedAt(Instant.now());
                refreshTokenRepository.save(entity);
            }
        });
    }

    @Transactional
    public void revokeAllSessionsForUser(UUID userId, String userScope) {
        refreshTokenRepository.revokeAllForUser(userId, userScope, Instant.now());
    }

    private IssuedToken createTokenInFamily(AuthenticatedUserPrincipal principal, UUID familyId) {
        String rawToken = generateOpaqueToken();
        RefreshTokenEntity entity = RefreshTokenEntity.builder()
                .id(UUID.randomUUID())
                .tokenHash(sha256Hex(rawToken))
                .tokenFamilyId(familyId)
                .userId(principal.getUserId())
                .userScope(principal.getUserScope())
                .organizationId(principal.getOrganizationId())
                .tenantKey(principal.getTenantKey())
                .tenantSchema(principal.getTenantSchema())
                .email(principal.getEmail())
                .expiresAt(Instant.now().plus(refreshTokenDays, ChronoUnit.DAYS))
                .build();
        refreshTokenRepository.save(entity);
        return new IssuedToken(rawToken, entity);
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to hash refresh token", e);
        }
    }

    public record IssuedToken(String rawToken, RefreshTokenEntity entity) {
    }

    public record RotatedRefreshToken(String newRawToken, RefreshTokenEntity entity) {
    }
}
