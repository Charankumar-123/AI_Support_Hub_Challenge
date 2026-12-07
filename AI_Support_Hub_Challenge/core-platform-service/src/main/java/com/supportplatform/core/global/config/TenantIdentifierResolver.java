package com.supportplatform.core.global.config;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.stereotype.Component;

@Component
public class TenantIdentifierResolver implements CurrentTenantIdentifierResolver {

    @Override
    public String resolveCurrentTenantIdentifier() {
        return TenantContextHolder.getTenantSchemaOrDefault();
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }
}
