package com.supportplatform.core.global.security;

import com.supportplatform.core.global.util.TenantIdentifierValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Short-TTL live status verifier ensuring deactivated/suspended agents and suspended/deactivated
 * organizations cannot continue using previously minted access tokens.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantUserStatusCache {

    private static final long CACHE_TTL_SECONDS = 5L;

    private record StatusEntry(boolean active, Instant expiresAt) {}

    private final JdbcTemplate jdbcTemplate;
    private final Map<String, StatusEntry> userCache = new ConcurrentHashMap<>();
    private final Map<UUID, StatusEntry> orgCache = new ConcurrentHashMap<>();

    public void evictUser(UUID orgId, UUID userId) {
        if (orgId != null && userId != null) {
            userCache.remove(orgId + ":" + userId);
        }
    }

    public void evictOrganization(UUID orgId) {
        if (orgId != null) {
            orgCache.remove(orgId);
        }
    }

    public boolean isTenantSessionActive(UUID orgId, String tenantSchema, UUID userId) {
        if (orgId == null || userId == null || tenantSchema == null) {
            return false;
        }
        Instant now = Instant.now();

        StatusEntry orgEntry = orgCache.get(orgId);
        boolean orgActive;
        if (orgEntry != null && orgEntry.expiresAt().isAfter(now)) {
            orgActive = orgEntry.active();
        } else {
            orgActive = queryOrgActive(orgId);
            orgCache.put(orgId, new StatusEntry(orgActive, now.plusSeconds(CACHE_TTL_SECONDS)));
        }
        if (!orgActive) {
            return false;
        }

        String userKey = orgId + ":" + userId;
        StatusEntry userEntry = userCache.get(userKey);
        if (userEntry != null && userEntry.expiresAt().isAfter(now)) {
            return userEntry.active();
        }
        boolean userActive = queryTenantUserActive(tenantSchema, userId);
        userCache.put(userKey, new StatusEntry(userActive, now.plusSeconds(CACHE_TTL_SECONDS)));
        return userActive;
    }

    private boolean queryOrgActive(UUID orgId) {
        try {
            String status = jdbcTemplate.queryForObject(
                    "SELECT status FROM public.organizations WHERE id = ?",
                    String.class,
                    orgId);
            return "ACTIVE".equalsIgnoreCase(status);
        } catch (Exception e) {
            log.debug("Org active check fallback: {}", e.getMessage());
            return true;
        }
    }

    private boolean queryTenantUserActive(String tenantSchema, UUID userId) {
        try {
            TenantIdentifierValidator.assertValidTenantSchemaName(tenantSchema);
            String status = jdbcTemplate.queryForObject(
                    "SELECT status FROM \"" + tenantSchema + "\".users WHERE id = ?",
                    String.class,
                    userId);
            return "ACTIVE".equalsIgnoreCase(status);
        } catch (Exception e) {
            log.debug("Tenant user active check fallback: {}", e.getMessage());
            return true;
        }
    }
}
