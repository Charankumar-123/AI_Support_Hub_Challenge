package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.workspace.entity.TicketAccessTokenEntity;
import com.supportplatform.core.modules.workspace.repository.TicketAccessTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Issues and verifies unguessable, expiring SHA-256 hashed access tokens for anonymous
 * customer ticket tracking links and OTP-verified portal sessions.
 */
@Service
@RequiredArgsConstructor
public class TicketAccessTokenService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Duration DEFAULT_LINK_TTL = Duration.ofHours(72);
    private static final Duration DEFAULT_OTP_SESSION_TTL = Duration.ofHours(6);

    private final TicketAccessTokenRepository tokenRepository;

    public record ValidatedToken(UUID ticketId, UUID customerId, String purpose, Instant expiresAt) {}

    @Transactional
    public String issueTrackingLinkToken(UUID ticketId, UUID customerId) {
        return issueToken(ticketId, customerId, "PUBLIC_TRACKING", DEFAULT_LINK_TTL);
    }

    @Transactional
    public String issueOtpSessionToken(UUID ticketId, UUID customerId) {
        return issueToken(ticketId, customerId, "OTP_SESSION", DEFAULT_OTP_SESSION_TTL);
    }

    @Transactional
    public String issueToken(UUID ticketId, UUID customerId, String purpose, Duration ttl) {
        byte[] entropy = new byte[32];
        SECURE_RANDOM.nextBytes(entropy);
        String rawToken = "tkt_" + Base64.getUrlEncoder().withoutPadding().encodeToString(entropy);
        String hash = sha256Hex(rawToken);
        Instant expiresAt = Instant.now().plus(ttl != null ? ttl : DEFAULT_LINK_TTL);

        tokenRepository.save(TicketAccessTokenEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .customerId(customerId)
                .tokenHash(hash)
                .tokenPurpose(purpose != null ? purpose : "PUBLIC_TRACKING")
                .expiresAt(expiresAt)
                .revoked(false)
                .build());
        return rawToken;
    }

    @Transactional
    public ValidatedToken requireValidToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(
                    "Ticket tracking requires an unguessable access token or OTP verification.",
                    HttpStatus.UNAUTHORIZED);
        }
        String hash = sha256Hex(rawToken.trim());
        TicketAccessTokenEntity token = tokenRepository.findByTokenHashAndRevokedFalse(hash)
                .orElseThrow(() -> new ApiException(
                        "Invalid or revoked ticket tracking token. Please verify with OTP.",
                        HttpStatus.UNAUTHORIZED));

        Instant now = Instant.now();
        if (token.getExpiresAt().isBefore(now)) {
            throw new ApiException(
                    "Ticket tracking token has expired. Please request a fresh OTP verification.",
                    HttpStatus.UNAUTHORIZED);
        }
        token.setLastAccessedAt(now);
        tokenRepository.save(token);
        return new ValidatedToken(token.getTicketId(), token.getCustomerId(), token.getTokenPurpose(), token.getExpiresAt());
    }

    private String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
