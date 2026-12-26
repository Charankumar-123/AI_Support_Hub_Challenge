package com.supportplatform.core.modules.widget.service;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.util.TenantIdentifierValidator;
import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.service.UnifiedCustomerIdentityService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.widget.dto.SupportWidgetCustomerContext;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.Key;
import java.util.function.Function;

/**
 * Cryptographically verifies short-lived signed SUPPORT_CUSTOMER JWTs issued by host backends
 * (e.g. E-commerce backend), resolves the tenant schema, and links/retrieves the verified customer.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SupportWidgetTokenService {

    private static final String EXPECTED_TOKEN_TYPE = "SUPPORT_CUSTOMER";

    private final OrganizationRepository organizationRepository;
    private final UnifiedCustomerIdentityService identityService;
    private final TransactionTemplate transactionTemplate;

    @Value("${platform.support-widget.token-secret}")
    private String supportWidgetTokenSecret;

    public record VerifiedWidgetClaims(
            String rawTenantId,
            String tenantKey,
            String externalCustomerId,
            String name,
            String email,
            String role
    ) {}

    public VerifiedWidgetClaims parseAndVerifyToken(String rawToken) {
        String token = extractBearer(rawToken);
        if (token == null || token.isBlank()) {
            throw new ApiException("Missing customer support authentication token.", HttpStatus.UNAUTHORIZED);
        }

        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(getSigningKey())
                    .build()
                    .parseClaimsJws(token)
                    .getBody();

            String tokenType = claims.get("tokenType", String.class);
            if (!EXPECTED_TOKEN_TYPE.equals(tokenType)) {
                throw new ApiException("Invalid support token type.", HttpStatus.UNAUTHORIZED);
            }

            String rawTenantId = claims.get("tenantId", String.class);
            Object customerIdObj = claims.get("customerId");
            String externalCustomerId = customerIdObj != null ? String.valueOf(customerIdObj) : claims.getSubject();

            if (rawTenantId == null || rawTenantId.isBlank() || externalCustomerId == null || externalCustomerId.isBlank()) {
                throw new ApiException("Support token missing tenantId or customerId claims.", HttpStatus.UNAUTHORIZED);
            }

            String tenantKey = TenantIdentifierValidator.normalizeAndValidateTenantKey(rawTenantId);
            String name = claims.get("name", String.class);
            String email = claims.get("email", String.class);
            String role = claims.get("role", String.class);

            return new VerifiedWidgetClaims(
                    rawTenantId.trim(),
                    tenantKey,
                    externalCustomerId.trim(),
                    (name != null && !name.isBlank()) ? name.trim() : "Customer",
                    (email != null && !email.isBlank()) ? email.trim().toLowerCase() : "",
                    (role != null && !role.isBlank()) ? role.trim() : "CUSTOMER"
            );
        } catch (ApiException ex) {
            throw ex;
        } catch (JwtException | IllegalArgumentException ex) {
            log.warn("Rejected invalid or expired widget support token: {}", ex.getMessage());
            throw new ApiException("Invalid or expired support token.", HttpStatus.UNAUTHORIZED);
        }
    }

    public <T> T executeAuthenticated(
            String authHeader,
            String supportHeader,
            String queryToken,
            Function<SupportWidgetCustomerContext, T> action) {
        String rawToken = resolveTokenString(authHeader, supportHeader, queryToken);
        VerifiedWidgetClaims claims = parseAndVerifyToken(rawToken);
        OrganizationEntity org = resolveActiveOrg(claims.tenantKey());

        try {
            TenantContextHolder.setTenantSchema(org.getTenantSchema());
            SupportWidgetCustomerContext ctx = transactionTemplate.execute(status -> {
                String handle = !claims.email().isBlank()
                        ? claims.email()
                        : "customer-" + claims.externalCustomerId();
                var resolved = identityService.resolveOrLinkCustomer(NormalizedInboundMessage.builder()
                        .tenantKey(org.getTenantKey())
                        .channelType(ChannelType.WEB_TEXT_CHAT)
                        .senderHandle(handle)
                        .senderName(claims.name())
                        .normalizedText("")
                        .preAuthenticatedSession(true)
                        .build());

                return new SupportWidgetCustomerContext(
                        org,
                        claims.rawTenantId(),
                        resolved.customerId(),
                        claims.externalCustomerId(),
                        claims.name(),
                        claims.email(),
                        claims.role()
                );
            });
            return action.apply(ctx);
        } finally {
            TenantContextHolder.clear();
        }
    }

    private OrganizationEntity resolveActiveOrg(String tenantKey) {
        OrganizationEntity org = organizationRepository.findByTenantKey(tenantKey)
                .orElseThrow(() -> new ApiException(
                        "Support Hub tenant '" + tenantKey + "' not found.", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equalsIgnoreCase(org.getStatus())) {
            throw new ApiException("Support Hub tenant is currently inactive.", HttpStatus.CONFLICT);
        }
        return org;
    }

    private String resolveTokenString(String authHeader, String supportHeader, String queryToken) {
        if (supportHeader != null && !supportHeader.isBlank()) {
            return supportHeader;
        }
        if (authHeader != null && !authHeader.isBlank()) {
            return authHeader;
        }
        if (queryToken != null && !queryToken.isBlank()) {
            return queryToken;
        }
        throw new ApiException("Missing support token.", HttpStatus.UNAUTHORIZED);
    }

    private String extractBearer(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return trimmed.substring(7).trim();
        }
        return trimmed;
    }

    private Key getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(supportWidgetTokenSecret.trim());
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
