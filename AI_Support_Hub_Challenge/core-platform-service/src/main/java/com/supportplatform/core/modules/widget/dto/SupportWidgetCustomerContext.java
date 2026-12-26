package com.supportplatform.core.modules.widget.dto;

import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;

import java.util.UUID;

public record SupportWidgetCustomerContext(
        OrganizationEntity organization,
        String rawTenantId,
        UUID customerId,
        String externalCustomerId,
        String name,
        String email,
        String role
) {}
