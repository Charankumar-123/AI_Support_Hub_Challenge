package com.supportplatform.core.global.security;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;

/**
 * Fail-fast startup guard preventing accidental production deployment with known dev fallback secrets
 * or insecure sandbox toggles.
 */
@Slf4j
@Component
public class ProductionSecurityGuard {

    private static final Set<String> PROD_PROFILES = Set.of("prod", "production", "staging");
    private static final String KNOWN_DEV_JWT = "ai-support-hub-enterprise-zero-trust-signing-key-2026-secret-256bit";
    private static final String KNOWN_DEV_GATEWAY = "edesk-internal-gateway-zero-trust-token-2026";

    private final Environment environment;
    private final String jwtSecret;
    private final String gatewaySharedSecret;
    private final boolean otpSandboxPreviewEnabled;

    public ProductionSecurityGuard(
            Environment environment,
            @Value("${platform.security.jwt.secret:}") String jwtSecret,
            @Value("${platform.security.gateway-shared-secret:}") String gatewaySharedSecret,
            @Value("${platform.security.otp-sandbox-preview-enabled:false}") boolean otpSandboxPreviewEnabled) {
        this.environment = environment;
        this.jwtSecret = jwtSecret;
        this.gatewaySharedSecret = gatewaySharedSecret;
        this.otpSandboxPreviewEnabled = otpSandboxPreviewEnabled;
    }

    @PostConstruct
    public void validateProductionSecrets() {
        boolean isProdLike = Arrays.stream(environment.getActiveProfiles())
                .map(String::toLowerCase)
                .anyMatch(PROD_PROFILES::contains);
        if (!isProdLike) {
            return;
        }
        if (jwtSecret == null || jwtSecret.length() < 32 || KNOWN_DEV_JWT.equals(jwtSecret)) {
            throw new IllegalStateException(
                    "SECURITY BLOCK: JWT_SIGNING_SECRET must be a unique >=32-byte secret in prod/staging profiles.");
        }
        if (gatewaySharedSecret == null || gatewaySharedSecret.length() < 24 || KNOWN_DEV_GATEWAY.equals(gatewaySharedSecret)) {
            throw new IllegalStateException(
                    "SECURITY BLOCK: GATEWAY_SHARED_SECRET must be a unique >=24-byte secret in prod/staging profiles.");
        }
        if (otpSandboxPreviewEnabled) {
            throw new IllegalStateException(
                    "SECURITY BLOCK: platform.security.otp-sandbox-preview-enabled cannot be true in prod/staging profiles.");
        }
        log.info("Production security guard passed: unique signing secrets and OTP privacy verified.");
    }
}
