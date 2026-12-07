package com.supportplatform.core.global.config;

import com.supportplatform.core.global.util.TenantIdentifierValidator;

public final class TenantContextHolder {

    public static final String DEFAULT_SCHEMA = "public";
    private static final ThreadLocal<String> CURRENT_TENANT_SCHEMA = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    public static void setTenantSchema(String tenantSchema) {
        if (tenantSchema == null || tenantSchema.isBlank() || DEFAULT_SCHEMA.equals(tenantSchema)) {
            CURRENT_TENANT_SCHEMA.set(DEFAULT_SCHEMA);
            return;
        }
        String normalized = tenantSchema.trim().toLowerCase();
        TenantIdentifierValidator.assertValidTenantSchemaName(normalized);
        CURRENT_TENANT_SCHEMA.set(normalized);
    }

    public static String getTenantSchemaOrDefault() {
        String schema = CURRENT_TENANT_SCHEMA.get();
        return (schema == null || schema.isBlank()) ? DEFAULT_SCHEMA : schema;
    }

    public static void clear() {
        CURRENT_TENANT_SCHEMA.remove();
    }
}
