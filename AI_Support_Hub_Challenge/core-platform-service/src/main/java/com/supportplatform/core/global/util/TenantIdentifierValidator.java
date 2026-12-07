package com.supportplatform.core.global.util;

import com.supportplatform.core.global.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Strict validator for organization tenant_key and PostgreSQL schema names (tenant_<key>).
 * Prevents SQL injection and reserved PostgreSQL schema squatting.
 */
public final class TenantIdentifierValidator {

    private static final Pattern TENANT_KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{2,30}$");
    private static final Pattern TENANT_SCHEMA_PATTERN = Pattern.compile("^tenant_[a-z][a-z0-9_]{2,30}$");

    private static final Set<String> RESERVED_KEYS = Set.of(
            "public", "pg_catalog", "information_schema", "pg_toast",
            "admin", "platform", "system", "root", "default", "internal", "support"
    );

    private TenantIdentifierValidator() {
    }

    public static String normalizeAndValidateTenantKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new ApiException("Organization tenant key is required.", HttpStatus.BAD_REQUEST);
        }
        String normalized = rawKey.trim().toLowerCase().replace("-", "_");
        if (RESERVED_KEYS.contains(normalized)) {
            throw new ApiException("The tenant key '" + normalized + "' is reserved and cannot be used.", HttpStatus.BAD_REQUEST);
        }
        if (!TENANT_KEY_PATTERN.matcher(normalized).matches()) {
            throw new ApiException(
                    "Tenant key must start with a lowercase letter and contain only 3 to 31 lowercase letters, digits, or underscores.",
                    HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    public static String toTenantSchemaName(String tenantKey) {
        String validKey = normalizeAndValidateTenantKey(tenantKey);
        return "tenant_" + validKey;
    }

    public static void assertValidTenantSchemaName(String schemaName) {
        if (schemaName == null || !TENANT_SCHEMA_PATTERN.matcher(schemaName).matches()) {
            throw new IllegalArgumentException("Invalid or unsafe tenant schema name: " + schemaName);
        }
    }
}
