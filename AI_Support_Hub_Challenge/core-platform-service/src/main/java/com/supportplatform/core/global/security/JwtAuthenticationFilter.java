package com.supportplatform.core.global.security;

import com.supportplatform.core.global.config.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Zero-Trust JWT Cookie & W3C Trace Filter inside core-platform-service.
 * Reads JWT strictly from HttpOnly 'edesk_access_token' cookie (or Bearer fallback for M2M),
 * verifies cryptographic signature, and populates both ROLE_* and FUNC_* authorities.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final AuthCookieService authCookieService;

    @Value("${platform.security.enforce-gateway-ingress:false}")
    private boolean enforceGatewayIngress;

    @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}")
    private String gatewaySharedSecret;

    @Autowired(required = false)
    private TenantUserStatusCache userStatusCache;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String traceId = request.getHeader("X-Trace-Id");
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString().replace("-", "");
        }
        String spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        MDC.put("traceId", traceId);
        MDC.put("spanId", spanId);
        response.setHeader("X-Trace-Id", traceId);

        if (enforceGatewayIngress && !request.getRequestURI().startsWith("/actuator")) {
            String gatewayToken = request.getHeader("X-Internal-Gateway-Secret");
            if (gatewayToken == null || !gatewaySharedSecret.equals(gatewayToken)) {
                log.warn("Blocked direct request bypassing API Gateway on path={}", request.getRequestURI());
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json");
                response.getWriter().write(
                        "{\"status\":\"ERROR\",\"success\":false,\"message\":\"Direct service access is forbidden. All requests must enter through api-gateway-service (:8080).\",\"httpStatus\":403,\"data\":null}");
                return;
            }
        }

        try {
            String requestUri = request.getRequestURI();
            boolean isPublicRoute = requestUri.startsWith("/api/v1/public/")
                    || requestUri.startsWith("/api/v1/conversations")
                    || requestUri.startsWith("/api/v1/attachments")
                    || requestUri.startsWith("/ws");
            String token = isPublicRoute ? null : extractAccessToken(request);
            if (token != null) {
                AuthenticatedUserPrincipal principal = jwtTokenProvider.parseAndVerifyToken(token);

                if ("TENANT".equalsIgnoreCase(principal.getUserScope()) && userStatusCache != null) {
                    boolean stillActive = userStatusCache.isTenantSessionActive(
                            principal.getOrganizationId(),
                            principal.getTenantSchema(),
                            principal.getUserId());
                    if (!stillActive) {
                        SecurityContextHolder.clearContext();
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                        response.setContentType("application/json");
                        response.getWriter().write(
                                "{\"status\":\"ERROR\",\"success\":false,\"message\":\"Session revoked: account or organization is no longer active.\",\"httpStatus\":401,\"data\":null}");
                        return;
                    }
                }

                TenantContextHolder.setTenantSchema(principal.getTenantSchema());
                MDC.put("tenantId", principal.getTenantSchema() != null ? principal.getTenantSchema() : "PUBLIC");
                MDC.put("userId", principal.getUserId().toString());

                List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                for (String role : principal.getRoles()) {
                    authorities.add(new SimpleGrantedAuthority(role.startsWith("ROLE_") ? role : "ROLE_" + role));
                }
                for (String func : principal.getFunctionalities()) {
                    authorities.add(new SimpleGrantedAuthority(func.startsWith("FUNC_") ? func : "FUNC_" + func));
                }

                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(principal, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
            filterChain.doFilter(request, response);
        } catch (Exception e) {
            log.warn("Invalid/expired JWT cookie on path={}: {}", request.getRequestURI(), e.getMessage());
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
        } finally {
            TenantContextHolder.clear();
            MDC.clear();
        }
    }

    private String extractAccessToken(HttpServletRequest request) {
        String cookieToken = authCookieService.extractCookieValue(request, AuthCookieService.ACCESS_TOKEN_COOKIE);
        if (cookieToken != null && !cookieToken.isBlank()) {
            return cookieToken;
        }
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim();
        }
        return null;
    }
}
