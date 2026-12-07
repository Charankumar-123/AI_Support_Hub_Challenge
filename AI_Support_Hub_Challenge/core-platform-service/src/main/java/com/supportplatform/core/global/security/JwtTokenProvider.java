package com.supportplatform.core.global.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    private final Key signingKey;
    private final long accessTokenValidityMinutes;

    public JwtTokenProvider(
            @Value("${platform.security.jwt.secret:ai-support-hub-enterprise-zero-trust-signing-key-2026-secret-256bit}") String jwtSecret,
            @Value("${platform.security.jwt.access-token-minutes:15}") long accessTokenValidityMinutes) {
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenValidityMinutes = accessTokenValidityMinutes;
    }

    public long getAccessTokenValiditySeconds() {
        return accessTokenValidityMinutes * 60L;
    }

    public String generateAccessToken(AuthenticatedUserPrincipal principal) {
        Instant now = Instant.now();
        Instant expiry = now.plus(accessTokenValidityMinutes, ChronoUnit.MINUTES);

        var builder = Jwts.builder()
                .setSubject(principal.getUserId().toString())
                .claim("user_scope", principal.getUserScope())
                .claim("tenant_id", principal.getTenantSchema() != null ? principal.getTenantSchema() : "public")
                .claim("email", principal.getEmail())
                .claim("full_name", principal.getFullName())
                .claim("roles", principal.getRoles() != null ? String.join(",", principal.getRoles()) : "")
                .claim("functionalities", principal.getFunctionalities() != null ? String.join(",", principal.getFunctionalities()) : "")
                .claim("entitlements", principal.getEntitlements() != null ? String.join(",", principal.getEntitlements()) : "")
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(expiry));

        if (principal.getOrganizationId() != null) {
            builder.claim("org_id", principal.getOrganizationId().toString());
        }
        if (principal.getTenantKey() != null) {
            builder.claim("tenant_key", principal.getTenantKey());
        }

        return builder.signWith(signingKey, SignatureAlgorithm.HS256).compact();
    }

    public AuthenticatedUserPrincipal parseAndVerifyToken(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(signingKey)
                .build()
                .parseClaimsJws(token)
                .getBody();

        String orgIdStr = claims.get("org_id", String.class);
        String userScope = claims.get("user_scope", String.class);

        return AuthenticatedUserPrincipal.builder()
                .userId(UUID.fromString(claims.getSubject()))
                .userScope(userScope != null ? userScope : "TENANT")
                .organizationId(orgIdStr != null && !orgIdStr.isBlank() ? UUID.fromString(orgIdStr) : null)
                .tenantSchema(claims.get("tenant_id", String.class))
                .tenantKey(claims.get("tenant_key", String.class))
                .email(claims.get("email", String.class))
                .fullName(claims.get("full_name", String.class))
                .roles(parseCsv(claims.get("roles", String.class)))
                .functionalities(parseCsv(claims.get("functionalities", String.class)))
                .entitlements(parseCsv(claims.get("entitlements", String.class)))
                .build();
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
    }
}
