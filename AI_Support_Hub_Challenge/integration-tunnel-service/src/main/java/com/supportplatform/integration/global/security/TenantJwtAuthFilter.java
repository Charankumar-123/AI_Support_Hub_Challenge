package com.supportplatform.integration.global.security;

import com.supportplatform.integration.global.multitenancy.TenantContextHolder;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Component
public class TenantJwtAuthFilter extends OncePerRequestFilter {

    private static final String ACCESS_COOKIE = "edesk_access_token";

    private final Key signingKey;
    private final boolean enforceGatewayIngress;
    private final String gatewaySharedSecret;

    public TenantJwtAuthFilter(
            @Value("${platform.security.jwt.secret:ai-support-hub-enterprise-zero-trust-signing-key-2026-secret-256bit}") String jwtSecret,
            @Value("${platform.security.enforce-gateway-ingress:true}") boolean enforceGatewayIngress,
            @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}") String gatewaySharedSecret) {
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        this.enforceGatewayIngress = enforceGatewayIngress;
        this.gatewaySharedSecret = gatewaySharedSecret;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (path.startsWith("/actuator/")) {
            chain.doFilter(request, response);
            return;
        }

        if (enforceGatewayIngress) {
            String headerSecret = request.getHeader("X-Internal-Gateway-Secret");
            if (headerSecret == null || !headerSecret.equals(gatewaySharedSecret)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json");
                response.getWriter().write("{\"status\":\"ERROR\",\"success\":false,\"message\":\"Direct access blocked. Route via API Gateway.\",\"httpStatus\":403,\"data\":null}");
                return;
            }
        }

        String token = extractToken(request);
        if (token != null && !token.isBlank()) {
            try {
                Claims claims = Jwts.parserBuilder().setSigningKey(signingKey).build().parseClaimsJws(token).getBody();
                List<String> roles = parseCsv(claims.get("roles", String.class));
                List<String> funcs = parseCsv(claims.get("functionalities", String.class));
                String orgIdStr = claims.get("org_id", String.class);

                TenantJwtPrincipal principal = TenantJwtPrincipal.builder()
                        .userId(UUID.fromString(claims.getSubject()))
                        .userScope(claims.get("user_scope", String.class))
                        .organizationId(orgIdStr != null && !orgIdStr.isBlank() ? UUID.fromString(orgIdStr) : null)
                        .tenantKey(claims.get("tenant_key", String.class))
                        .tenantSchema(claims.get("tenant_id", String.class))
                        .email(claims.get("email", String.class))
                        .fullName(claims.get("full_name", String.class))
                        .roles(roles)
                        .functionalities(funcs)
                        .build();

                List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                roles.forEach(r -> authorities.add(new SimpleGrantedAuthority("ROLE_" + r)));
                funcs.forEach(f -> authorities.add(new SimpleGrantedAuthority("FUNC_" + f)));

                TenantContextHolder.setTenantSchema(principal.getTenantSchema());
                MDC.put("tenantId", principal.getTenantSchema() != null ? principal.getTenantSchema() : "PUBLIC");
                MDC.put("userId", principal.getUserId().toString());
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(principal, null, authorities));
            } catch (Exception ignored) {
                TenantContextHolder.clear();
                SecurityContextHolder.clearContext();
            }
        }

        try {
            chain.doFilter(request, response);
        } finally {
            TenantContextHolder.clear();
            MDC.clear();
        }
    }

    private String extractToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if (ACCESS_COOKIE.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                    return c.getValue().trim();
                }
            }
        }
        String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return null;
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isBlank()).toList();
    }
}
