package com.supportplatform.gateway.filter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.List;
import java.util.UUID;

/**
 * Edge Gateway Zero-Trust Filter:
 * 1. Strips all spoofable client identity/tenant/permission headers on ingress.
 * 2. Generates/propagates W3C traceId and spanId + internal gateway trust header.
 * 3. Reads JWT strictly from HttpOnly 'edesk_access_token' cookie (or Bearer header for M2M clients).
 * 4. Enforces PLATFORM vs TENANT scope boundaries and subscription entitlements before routing.
 */
@Component
@Slf4j
public class ZeroTrustGatewaySecurityFilter implements GlobalFilter, Ordered {

    public static final String ACCESS_TOKEN_COOKIE = "edesk_access_token";

    private static final List<String> PUBLIC_PATH_PREFIXES = List.of(
            "/api/v1/public/",
            "/api/v1/conversations",
            "/api/v1/attachments",
            "/ws",
            "/api/v1/voice/public/",
            "/ws/voice/",
            "/api/v1/auth/login",
            "/api/v1/auth/platform/login",
            "/api/v1/auth/accept-invite",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout",
            "/actuator/"
    );

    @Value("${platform.security.jwt.secret:ai-support-hub-enterprise-zero-trust-signing-key-2026-secret-256bit}")
    private String jwtSecret;

    @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}")
    private String gatewaySharedSecret;

    @Override
    public int getOrder() {
        return -100;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (request.getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }

        String traceId = resolveOrGenerateTraceId(request.getHeaders());
        String spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String path = request.getURI().getPath();

        // 0. Never allow external callers to reach internal server-to-server endpoints through the edge gateway
        if (path.contains("/internal/")) {
            log.warn("Blocked external request targeting internal endpoint path={}, traceId={}", path, traceId);
            return rejectRequest(exchange.getResponse(), HttpStatus.FORBIDDEN,
                    "Internal service endpoints are not accessible externally.", traceId);
        }

        // 1. Always strip spoofed client identity/tenant/permission headers at ingress
        ServerHttpRequest.Builder cleanBuilder = request.mutate()
                .headers(headers -> {
                    headers.remove("X-Tenant-ID");
                    headers.remove("X-User-ID");
                    headers.remove("X-User-Scope");
                    headers.remove("X-User-Roles");
                    headers.remove("X-Functionalities");
                    headers.remove("X-Entitlements");
                    headers.remove("X-Internal-Gateway-Secret");
                    headers.set("X-Internal-Gateway-Secret", gatewaySharedSecret);
                    headers.set("X-Trace-Id", traceId);
                    headers.set("X-Span-Id", spanId);
                    headers.set("X-Correlation-ID", traceId);
                });

        exchange.getResponse().getHeaders().set("X-Trace-Id", traceId);

        if (isPublicRoute(path)) {
            return chain.filter(exchange.mutate().request(cleanBuilder.build()).build());
        }

        // 2. Protected route: Extract JWT from HttpOnly cookie (primary) or Bearer header (M2M fallback)
        String token = extractAccessToken(request);
        if (token == null || token.isBlank()) {
            return rejectRequest(exchange.getResponse(), HttpStatus.UNAUTHORIZED,
                    "Authentication required. Missing verified session cookie.", traceId);
        }

        try {
            Key signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(signingKey)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();

            String userId = claims.getSubject();
            String userScope = claims.get("user_scope", String.class);
            String tenantId = claims.get("tenant_id", String.class);
            String roles = claims.get("roles", String.class);
            String functionalities = claims.get("functionalities", String.class);
            String entitlements = claims.get("entitlements", String.class);

            if (userId == null || userScope == null) {
                return rejectRequest(exchange.getResponse(), HttpStatus.UNAUTHORIZED,
                        "Token missing mandatory cryptographic identity claims.", traceId);
            }

            // 3. Enforce strict Control Plane vs Tenant Data Plane scope separation
            if (path.startsWith("/api/v1/platform/") && !"PLATFORM".equals(userScope)) {
                return rejectRequest(exchange.getResponse(), HttpStatus.FORBIDDEN,
                        "Platform Control Plane access requires a verified Platform Staff session.", traceId);
            }
            if ((path.startsWith("/api/v1/workspace/")
                    || path.startsWith("/api/v1/tenant/")
                    || path.startsWith("/api/v1/ai/")
                    || path.startsWith("/api/v1/tools/")
                    || path.startsWith("/api/v1/knowledge/")
                    || path.startsWith("/api/v1/integrations/")) && !"TENANT".equals(userScope)) {
                return rejectRequest(exchange.getResponse(), HttpStatus.FORBIDDEN,
                        "Tenant Data Plane access requires a verified Organization session.", traceId);
            }

            // 4. Enforce subscription entitlement route guard
            if (path.startsWith("/api/v1/voice/") && (entitlements == null || !entitlements.contains("VOICE_STREAMING"))) {
                return rejectRequest(exchange.getResponse(), HttpStatus.FORBIDDEN,
                        "Active subscription plan does not include the VOICE_STREAMING entitlement.", traceId);
            }

            ServerHttpRequest verifiedRequest = cleanBuilder
                    .header("X-User-ID", userId)
                    .header("X-User-Scope", userScope)
                    .header("X-Tenant-ID", tenantId != null ? tenantId : "public")
                    .header("X-User-Roles", roles != null ? roles : "")
                    .header("X-Functionalities", functionalities != null ? functionalities : "")
                    .header("X-Entitlements", entitlements != null ? entitlements : "")
                    .build();

            return chain.filter(exchange.mutate().request(verifiedRequest).build());
        } catch (Exception e) {
            log.warn("Rejected invalid/expired JWT on path={}, traceId={}: {}", path, traceId, e.getMessage());
            return rejectRequest(exchange.getResponse(), HttpStatus.UNAUTHORIZED,
                    "Session expired or invalid access token.", traceId);
        }
    }

    private String extractAccessToken(ServerHttpRequest request) {
        HttpCookie cookie = request.getCookies().getFirst(ACCESS_TOKEN_COOKIE);
        if (cookie != null && cookie.getValue() != null && !cookie.getValue().isBlank()) {
            return cookie.getValue().trim();
        }
        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim();
        }
        return null;
    }

    private boolean isPublicRoute(String path) {
        return PUBLIC_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private String resolveOrGenerateTraceId(HttpHeaders headers) {
        String existing = headers.getFirst("X-Trace-Id");
        if (existing != null && !existing.isBlank()) {
            return existing.trim();
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    private Mono<Void> rejectRequest(ServerHttpResponse response, HttpStatus status, String message, String traceId) {
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = String.format(
                "{\"status\":\"ERROR\",\"success\":false,\"message\":\"%s\",\"httpStatus\":%d,\"traceId\":\"%s\",\"data\":null}",
                message, status.value(), traceId
        );
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
