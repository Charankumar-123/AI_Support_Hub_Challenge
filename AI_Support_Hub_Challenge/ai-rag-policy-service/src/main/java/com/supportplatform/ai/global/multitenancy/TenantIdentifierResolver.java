package com.supportplatform.ai.global.multitenancy;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.stereotype.Component;

@Component
public class TenantIdentifierResolver implements CurrentTenantIdentifierResolver {

    @Override
    public String resolveCurrentTenantIdentifier() {
        return TenantContextHolder.getTenantSchema();
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }
}
