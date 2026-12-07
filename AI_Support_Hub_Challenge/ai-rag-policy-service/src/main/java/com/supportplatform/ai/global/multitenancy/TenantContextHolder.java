package com.supportplatform.ai.global.multitenancy;

import java.util.regex.Pattern;

/**
 * ThreadLocal Tenant Schema Context Holder for ai-rag-policy-service.
 * Always cleared in servlet filter finally blocks to prevent thread-pool leakage.
 */
public final class TenantContextHolder {

    public static final String DEFAULT_SCHEMA = "public";
    private static final Pattern SAFE_TENANT_SCHEMA = Pattern.compile("^tenant_[a-z][a-z0-9_]{2,31}$");

    private static final ThreadLocal<String> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    public static void setTenantSchema(String tenantSchema) {
        if (tenantSchema == null || tenantSchema.isBlank() || DEFAULT_SCHEMA.equals(tenantSchema)) {
            CURRENT_TENANT.set(DEFAULT_SCHEMA);
            return;
        }
        String normalized = tenantSchema.trim().toLowerCase();
        if (!SAFE_TENANT_SCHEMA.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid tenant schema identifier: " + tenantSchema);
        }
        CURRENT_TENANT.set(normalized);
    }

    public static String getTenantSchema() {
        String schema = CURRENT_TENANT.get();
        return (schema != null && !schema.isBlank()) ? schema : DEFAULT_SCHEMA;
    }

    public static void clear() {
        CURRENT_TENANT.remove();
    }
}
