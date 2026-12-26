package com.supportplatform.core.modules.widget.service;

import com.supportplatform.core.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionPlanEntity;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionPlanRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.interservice.client.DownstreamSchemaProvisioningGrpcClient;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Idempotently provisions the default 'ecommerce_tenant' (accepting 'ecommerce-tenant' in widget tokens)
 * so the E-commerce website chat widget works out of the box on boot.
 */
@Component
@Order(3)
@Slf4j
@RequiredArgsConstructor
public class EcommerceTenantBootstrapRunner implements ApplicationRunner {

    private static final String TENANT_KEY = "ecommerce_tenant";
    private static final String TENANT_SCHEMA = "tenant_ecommerce_tenant";

    private final OrganizationRepository organizationRepository;
    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final CreditWalletRepository walletRepository;
    private final TenantFlywayMigrationRunner migrationRunner;
    private final DownstreamSchemaProvisioningGrpcClient downstreamGrpcClient;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;

    @Value("${platform.support-widget.bootstrap-ecommerce-tenant:true}")
    private boolean bootstrapEnabled;

    @Override
    public void run(ApplicationArguments args) {
        if (!bootstrapEnabled) {
            return;
        }
        try {
            OrganizationEntity org = ensurePublicControlPlaneRecords();
            migrationRunner.provisionAndMigrateTenantSchema(TENANT_SCHEMA);
            seedTenantWorkspaceDefaults();
            provisionDownstreamSchemasBestEffort(org);
            log.info("Verified default E-commerce Support Hub tenant: tenantKey={}, schema={}", TENANT_KEY, TENANT_SCHEMA);
        } catch (Exception ex) {
            log.warn("Deferred default E-commerce tenant bootstrap: {}", ex.getMessage());
        }
    }

    private OrganizationEntity ensurePublicControlPlaneRecords() {
        return transactionTemplate.execute(status -> {
            OrganizationEntity org = organizationRepository.findByTenantKey(TENANT_KEY)
                    .orElseGet(() -> organizationRepository.save(OrganizationEntity.builder()
                            .id(UUID.randomUUID())
                            .tenantKey(TENANT_KEY)
                            .tenantSchema(TENANT_SCHEMA)
                            .name("ModernStore E-Commerce")
                            .industryType("ECOMMERCE")
                            .isolationMode("SCHEMA_PER_TENANT")
                            .status("ACTIVE")
                            .defaultTimezone("Asia/Kolkata")
                            .defaultLanguage("en")
                            .build()));

            if (subscriptionRepository.findByOrganizationId(org.getId()).isEmpty()) {
                SubscriptionPlanEntity plan = planRepository.findById("GROWTH")
                        .orElseGet(() -> planRepository.findAll().stream().findFirst().orElse(null));
                if (plan != null) {
                    Instant now = Instant.now();
                    subscriptionRepository.save(SubscriptionEntity.builder()
                            .id(UUID.randomUUID())
                            .organizationId(org.getId())
                            .planCode(plan.getPlanCode())
                            .billingCycle("MONTHLY")
                            .includedMonthlyCredits(plan.getIncludedMonthlyCredits())
                            .aiMonthlyLimitCredits(plan.getIncludedMonthlyCredits())
                            .maxAgentSeats(plan.getMaxAgentSeats())
                            .entitlements(plan.getEntitlements())
                            .status("ACTIVE")
                            .currentPeriodStart(now)
                            .currentPeriodEnd(now.plus(30, ChronoUnit.DAYS))
                            .build());

                    BigDecimal initialCredits = BigDecimal.valueOf(plan.getIncludedMonthlyCredits()).setScale(2);
                    if (walletRepository.findByOrganizationId(org.getId()).isEmpty()) {
                        walletRepository.save(CreditWalletEntity.builder()
                                .id(UUID.randomUUID())
                                .organizationId(org.getId())
                                .availableCredits(initialCredits)
                                .reservedCredits(BigDecimal.ZERO.setScale(2))
                                .lifetimeGrantedCredits(initialCredits)
                                .lifetimeConsumedCredits(BigDecimal.ZERO.setScale(2))
                                .autoRechargeEnabled(true)
                                .autoRechargeThreshold(BigDecimal.valueOf(2000).setScale(2))
                                .autoRechargeAmount(BigDecimal.valueOf(27500).setScale(2))
                                .build());
                    }
                }
            }
            return org;
        });
    }

    private void seedTenantWorkspaceDefaults() {
        Integer userCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + TENANT_SCHEMA + "\".users WHERE LOWER(email) = 'admin@modernstore.com'",
                Integer.class);
        if (userCount == null || userCount == 0) {
            jdbcTemplate.update(
                    "INSERT INTO \"" + TENANT_SCHEMA + "\".users (id, email, full_name, phone, password_hash, role_code, status) "
                            + "VALUES (?, 'admin@modernstore.com', 'ModernStore Support Admin', '+919000000001', ?, 'ORG_ADMIN', 'ACTIVE') "
                            + "ON CONFLICT (email) DO NOTHING",
                    UUID.randomUUID(),
                    passwordEncoder.encode("Admin#2026"));
        }

        Integer deptCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + TENANT_SCHEMA + "\".departments", Integer.class);
        if (deptCount == null || deptCount == 0) {
            UUID generalDeptId = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO \"" + TENANT_SCHEMA + "\".departments (id, code, name, description, is_default) "
                            + "VALUES (?, 'GENERAL', 'General Customer Support', 'Primary omnichannel e-commerce support', true) "
                            + "ON CONFLICT (code) DO NOTHING",
                    generalDeptId);
            jdbcTemplate.update(
                    "INSERT INTO \"" + TENANT_SCHEMA + "\".departments (id, code, name, description, is_default) "
                            + "VALUES (?, 'OPERATIONS', 'Orders & Returns', 'Order tracking, returns, and refund escalations', false) "
                            + "ON CONFLICT (code) DO NOTHING",
                    UUID.randomUUID());
            jdbcTemplate.update(
                    "INSERT INTO \"" + TENANT_SCHEMA + "\".support_teams (id, department_id, name, routing_strategy) "
                            + "VALUES (?, ?, 'ModernStore Tier-1 Support', 'LEAST_LOADED')",
                    UUID.randomUUID(), generalDeptId);
        }

        jdbcTemplate.update(
                "INSERT INTO \"" + TENANT_SCHEMA + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) "
                        + "VALUES (?, 'CRITICAL', 5, 60, true) ON CONFLICT (priority) DO NOTHING", UUID.randomUUID());
        jdbcTemplate.update(
                "INSERT INTO \"" + TENANT_SCHEMA + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) "
                        + "VALUES (?, 'HIGH', 15, 240, true) ON CONFLICT (priority) DO NOTHING", UUID.randomUUID());
        jdbcTemplate.update(
                "INSERT INTO \"" + TENANT_SCHEMA + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) "
                        + "VALUES (?, 'MEDIUM', 60, 720, true) ON CONFLICT (priority) DO NOTHING", UUID.randomUUID());
        jdbcTemplate.update(
                "INSERT INTO \"" + TENANT_SCHEMA + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) "
                        + "VALUES (?, 'LOW', 240, 2880, true) ON CONFLICT (priority) DO NOTHING", UUID.randomUUID());

        jdbcTemplate.update(
                "UPDATE \"" + TENANT_SCHEMA + "\".channel_configs "
                        + "SET welcome_message = 'Hi! Welcome to ModernStore Support. Ask me about orders, tracking, returns, or attach a screenshot — I''m here to help.' "
                        + "WHERE channel_type = 'WEB_TEXT_CHAT'");
    }

    private void provisionDownstreamSchemasBestEffort(OrganizationEntity org) {
        ProvisionTenantSchemaRequest req = ProvisionTenantSchemaRequest.builder()
                .organizationId(org.getId().toString())
                .tenantKey(TENANT_KEY)
                .tenantSchema(TENANT_SCHEMA)
                .organizationName(org.getName())
                .industryType(org.getIndustryType())
                .defaultTimezone(org.getDefaultTimezone())
                .defaultLanguage(org.getDefaultLanguage())
                .traceId("bootstrap-ecommerce")
                .build();
        try {
            downstreamGrpcClient.provisionAiTenantSchema(req);
        } catch (Exception ex) {
            log.debug("AI schema bootstrap skipped/deferred (service may still be starting): {}", ex.getMessage());
        }
        try {
            downstreamGrpcClient.provisionIntegrationTenantSchema(req);
        } catch (Exception ex) {
            log.debug("Integration schema bootstrap skipped/deferred (service may still be starting): {}", ex.getMessage());
        }
    }
}
