package com.supportplatform.integration.modules.studio;

import com.supportplatform.integration.global.multitenancy.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Ensures the default 'tenant_ecommerce_tenant' schema has its REST E-commerce integration
 * and /api/support/* tool mappings seeded idempotently on startup.
 */
@Component
@Order(2)
@Slf4j
@RequiredArgsConstructor
public class EcommerceIntegrationBootstrapRunner implements ApplicationRunner {

    private static final String ECOMMERCE_SCHEMA = "tenant_ecommerce_tenant";

    private final RestToolExecutionService restToolExecutionService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (!restToolExecutionService.findExistingTenantSchemas().contains(ECOMMERCE_SCHEMA)) {
                return;
            }
            TenantContextHolder.setTenantSchema(ECOMMERCE_SCHEMA);
            int inserted = restToolExecutionService.seedDefaultEcommerceRestIntegration(
                    ECOMMERCE_SCHEMA, "ModernStore E-Commerce");
            if (inserted > 0) {
                log.info("Seeded {} E-commerce REST tool mappings in {}", inserted, ECOMMERCE_SCHEMA);
            }
        } catch (Exception ex) {
            log.warn("Deferred E-commerce integration bootstrap for {}: {}", ECOMMERCE_SCHEMA, ex.getMessage());
        } finally {
            TenantContextHolder.clear();
        }
    }
}
