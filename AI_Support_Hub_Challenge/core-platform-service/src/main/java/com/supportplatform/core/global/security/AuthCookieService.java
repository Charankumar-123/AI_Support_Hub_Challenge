package com.supportplatform.core.global.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Manages HttpOnly, SameSite=Lax cookies for Zero-Trust browser sessions:
 * - edesk_access_token  (Short-lived 15-min JWT)
 * - edesk_refresh_token (7-day rotating opaque refresh token scoped to /api/v1/auth)
 * - edesk_onboarding_claim (30-min one-time onboarding auto-login cookie)
 */
@Service
public class AuthCookieService {

    public static final String ACCESS_TOKEN_COOKIE = "edesk_access_token";
    public static final String REFRESH_TOKEN_COOKIE = "edesk_refresh_token";
    public static final String ONBOARDING_CLAIM_COOKIE = "edesk_onboarding_claim";
    // Non-sensitive UI hint cookie (no token/PII): tells frontend whether to hydrate /auth/me on boot
    public static final String SESSION_HINT_COOKIE = "edesk_session_active";

    @Value("${platform.security.cookie.secure:false}")
    private boolean secureCookie;

    @Value("${platform.security.cookie.same-site:Lax}")
    private String sameSite;

    public void attachAuthCookies(
            HttpServletResponse response,
            String accessToken,
            long accessTokenMaxAgeSeconds,
            String refreshToken,
            long refreshTokenMaxAgeSeconds) {
        ResponseCookie accessCookie = ResponseCookie.from(ACCESS_TOKEN_COOKIE, accessToken)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/")
                .maxAge(Duration.ofSeconds(accessTokenMaxAgeSeconds))
                .build();

        ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE, refreshToken)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/api/v1/auth")
                .maxAge(Duration.ofSeconds(refreshTokenMaxAgeSeconds))
                .build();

        ResponseCookie hintCookie = ResponseCookie.from(SESSION_HINT_COOKIE, "1")
                .httpOnly(false)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/")
                .maxAge(Duration.ofSeconds(refreshTokenMaxAgeSeconds))
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, hintCookie.toString());
    }

    public void clearAuthCookies(HttpServletResponse response) {
        ResponseCookie clearAccess = ResponseCookie.from(ACCESS_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/")
                .maxAge(0)
                .build();

        ResponseCookie clearRefresh = ResponseCookie.from(REFRESH_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/api/v1/auth")
                .maxAge(0)
                .build();

        ResponseCookie clearHint = ResponseCookie.from(SESSION_HINT_COOKIE, "")
                .httpOnly(false)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/")
                .maxAge(0)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, clearAccess.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefresh.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, clearHint.toString());
    }

    public void attachOnboardingClaimCookie(HttpServletResponse response, String rawClaimToken) {
        ResponseCookie claimCookie = ResponseCookie.from(ONBOARDING_CLAIM_COOKIE, rawClaimToken)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/api/v1/public/onboarding")
                .maxAge(Duration.ofMinutes(30))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, claimCookie.toString());
    }

    public void clearOnboardingClaimCookie(HttpServletResponse response) {
        ResponseCookie clearClaim = ResponseCookie.from(ONBOARDING_CLAIM_COOKIE, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(sameSite)
                .path("/api/v1/public/onboarding")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, clearClaim.toString());
    }

    public String extractCookieValue(HttpServletRequest request, String cookieName) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue().trim();
            }
        }
        return null;
    }
}
