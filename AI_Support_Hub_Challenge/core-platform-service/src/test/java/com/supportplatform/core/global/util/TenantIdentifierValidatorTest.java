package com.supportplatform.core.global.util;

import com.supportplatform.core.global.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantIdentifierValidatorTest {

    @Test
    void shouldNormalizeValidTenantKeysAndConvertToSchemaName() {
        assertThat(TenantIdentifierValidator.normalizeAndValidateTenantKey("Acme-Commerce")).isEqualTo("acme_commerce");
        assertThat(TenantIdentifierValidator.toTenantSchemaName("Apollo-Health-01")).isEqualTo("tenant_apollo_health_01");
    }

    @Test
    void shouldRejectReservedPostgresSchemasAndSqlInjectionAttempts() {
        assertThatThrownBy(() -> TenantIdentifierValidator.normalizeAndValidateTenantKey("public"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("reserved");

        assertThatThrownBy(() -> TenantIdentifierValidator.normalizeAndValidateTenantKey("pg_catalog"))
                .isInstanceOf(ApiException.class);

        assertThatThrownBy(() -> TenantIdentifierValidator.normalizeAndValidateTenantKey("acme; DROP SCHEMA public CASCADE;"))
                .isInstanceOf(ApiException.class);
    }
}
