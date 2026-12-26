package com.supportplatform.core.modules.tenant.saga;

import com.supportplatform.core.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.core.modules.billing.entity.CreditLedgerEntryEntity;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.entity.PaymentTransactionEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionPlanEntity;
import com.supportplatform.core.modules.billing.repository.CreditLedgerEntryRepository;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.PaymentTransactionRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionPlanRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.tenant.entity.OnboardingRegistrationEntity;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantProvisioningSagaLogEntity;
import com.supportplatform.core.modules.tenant.interservice.client.DownstreamSchemaProvisioningGrpcClient;
import com.supportplatform.core.modules.tenant.repository.OnboardingRegistrationRepository;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Centralized Two-Phase Saga Orchestrator for Tenant Provisioning:
 *
 * Phase A (Financial & Control Plane Commit in 'public' schema):
 *   Commits PaymentTransaction=CAPTURED, Organization(status=PROVISIONING), Subscription,
 *   and CreditWallet + CreditLedgerEntry (PLAN_GRANT & TOP_UP_PURCHASE) in an isolated transaction.
 *   Never rolled back if a downstream database/gRPC step fails.
 *
 * Phase B (Cross-Service Data Plane Schema Provisioning across all 3 DBs):
 *   Step B1: Migrate & seed tenant_<key> in core_platform_db (Roles, Departments, SLA Policies, ORG_ADMIN user).
 *   Step B2: gRPC ProvisionTenantSchema on 3. ai-rag-policy-service (ai_knowledge_db).
 *   Step B3: gRPC ProvisionTenantSchema on 4. integration-tunnel-service (integration_tunnel_db).
 *   Step B4: Activate Organization (status=ACTIVE) & mark Saga COMPLETED.
 *
 * Compensating Rollback on Phase B Failure:
 *   Rolls back partial tenant_<key> schemas in reverse order (Integration -> AI -> Core)
 *   and marks Saga FAILED_RETRYABLE for automatic self-healing retry without re-charging.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantProvisioningSagaOrchestrator {

    private final TransactionTemplate transactionTemplate;
    private final OnboardingRegistrationRepository registrationRepository;
    private final OrganizationRepository organizationRepository;
    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final CreditWalletRepository walletRepository;
    private final CreditLedgerEntryRepository ledgerRepository;
    private final PaymentTransactionRepository paymentRepository;
    private final TenantProvisioningSagaLogRepository sagaLogRepository;
    private final TenantFlywayMigrationRunner coreMigrationRunner;
    private final DownstreamSchemaProvisioningGrpcClient downstreamGrpcClient;
    private final JdbcTemplate jdbcTemplate;

    public TenantProvisioningSagaLogEntity executeFullOnboardingSaga(
            UUID registrationId,
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature,
            long capturedAmountPaise,
            String verifiedVia) {
        // Phase A: Commit Payment, Organization, Subscription & Credit Wallet in an isolated transaction
        TenantProvisioningSagaLogEntity sagaLog = transactionTemplate.execute(
                status -> commitPhaseAFinancialAndControlPlane(
                        registrationId, razorpayOrderId, razorpayPaymentId,
                        razorpaySignature, capturedAmountPaise, verifiedVia)
        );
        if (sagaLog == null) {
            throw new IllegalStateException("Failed to initialize provisioning saga for registrationId=" + registrationId);
        }
        if ("COMPLETED".equals(sagaLog.getSagaStatus())) {
            return sagaLog;
        }
        // Phase B: Execute 3-Database Tenant Data Plane Provisioning with Compensating Rollback
        return executePhaseBDataPlaneProvisioning(registrationId);
    }

    public TenantProvisioningSagaLogEntity executePhaseBDataPlaneProvisioning(UUID registrationId) {
        OnboardingRegistrationEntity reg = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new IllegalArgumentException("Registration not found: " + registrationId));
        TenantProvisioningSagaLogEntity sagaLog = sagaLogRepository.findByRegistrationId(registrationId)
                .orElseThrow(() -> new IllegalStateException("Saga log not found for registrationId=" + registrationId));

        if ("COMPLETED".equals(sagaLog.getSagaStatus())) {
            return sagaLog;
        }

        String tenantSchema = reg.getTenantSchema();
        String traceId = MDC.get("traceId") != null ? MDC.get("traceId") : UUID.randomUUID().toString().replace("-", "");

        try {
            updateSagaStep(sagaLog.getId(), "STEP_2_CORE_TENANT_SCHEMA", "IN_PROGRESS", false, false, false, null);

            // Step B1: Migrate & Seed tenant_<key> in core_platform_db
            coreMigrationRunner.provisionAndMigrateTenantSchema(tenantSchema);
            seedCoreTenantIamAndSupportDefaults(reg);
            updateSagaStep(sagaLog.getId(), "STEP_3_AI_TENANT_SCHEMA", "IN_PROGRESS", true, false, false, null);

            // Step B2: Provision tenant_<key> in ai_knowledge_db via gRPC
            ProvisionTenantSchemaRequest grpcReq = ProvisionTenantSchemaRequest.builder()
                    .organizationId(reg.getOrganizationId().toString())
                    .tenantKey(reg.getTenantKey())
                    .tenantSchema(tenantSchema)
                    .organizationName(reg.getOrganizationName())
                    .industryType(reg.getIndustryType())
                    .defaultTimezone(reg.getDefaultTimezone())
                    .defaultLanguage(reg.getDefaultLanguage())
                    .traceId(traceId)
                    .build();

            downstreamGrpcClient.provisionAiTenantSchema(grpcReq);
            updateSagaStep(sagaLog.getId(), "STEP_4_INTEGRATION_TENANT_SCHEMA", "IN_PROGRESS", true, true, false, null);

            // Step B3: Provision tenant_<key> in integration_tunnel_db via gRPC
            downstreamGrpcClient.provisionIntegrationTenantSchema(grpcReq);

            // Step B4: Mark Organization ACTIVE & Saga COMPLETED
            return transactionTemplate.execute(status -> {
                OrganizationEntity org = organizationRepository.findById(reg.getOrganizationId()).orElseThrow();
                org.setStatus("ACTIVE");
                organizationRepository.save(org);

                OnboardingRegistrationEntity lockedReg = registrationRepository.findByIdForUpdate(registrationId).orElseThrow();
                lockedReg.setStatus("ACTIVE");
                registrationRepository.save(lockedReg);

                TenantProvisioningSagaLogEntity completedSaga = sagaLogRepository.findById(sagaLog.getId()).orElseThrow();
                completedSaga.setCurrentStep("STEP_5_TENANT_ACTIVATED");
                completedSaga.setSagaStatus("COMPLETED");
                completedSaga.setCoreSchemaReady(true);
                completedSaga.setAiSchemaReady(true);
                completedSaga.setIntegrationSchemaReady(true);
                completedSaga.setLastError(null);
                completedSaga.setNextRetryAt(null);
                log.info("Successfully completed 3-DB TenantProvisioningSaga for tenantSchema={}", tenantSchema);
                return sagaLogRepository.save(completedSaga);
            });
        } catch (Exception ex) {
            log.error("Phase B TenantProvisioningSaga failed for tenantSchema={}, triggering reverse-order compensating rollback",
                    tenantSchema, ex);
            return compensateDataPlaneAndScheduleRetry(registrationId, sagaLog.getId(), tenantSchema, traceId, ex.getMessage());
        }
    }

    protected TenantProvisioningSagaLogEntity commitPhaseAFinancialAndControlPlane(
            UUID registrationId,
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature,
            long capturedAmountPaise,
            String verifiedVia) {
        OnboardingRegistrationEntity reg = registrationRepository.findByIdForUpdate(registrationId)
                .orElseThrow(() -> new IllegalArgumentException("Registration not found: " + registrationId));

        PaymentTransactionEntity paymentTx = paymentRepository.findByRazorpayOrderId(razorpayOrderId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown Razorpay order ID: " + razorpayOrderId));

        if (!paymentTx.getRegistrationId().equals(registrationId)) {
            throw new SecurityException("Razorpay order ID does not belong to registration " + registrationId);
        }
        if (capturedAmountPaise != paymentTx.getExpectedAmountPaise()) {
            throw new SecurityException("Captured amount mismatch: expected=" + paymentTx.getExpectedAmountPaise()
                    + ", actual=" + capturedAmountPaise);
        }

        // Idempotency check if Phase A already ran
        var existingSagaOpt = sagaLogRepository.findByRegistrationId(registrationId);
        if (existingSagaOpt.isPresent()) {
            return existingSagaOpt.get();
        }

        String traceId = MDC.get("traceId");

        // 1. Mark PaymentTransaction CAPTURED
        paymentTx.setRazorpayPaymentId(razorpayPaymentId);
        paymentTx.setRazorpaySignature(razorpaySignature);
        paymentTx.setCapturedAmountPaise(capturedAmountPaise);
        paymentTx.setStatus("CAPTURED");
        paymentTx.setVerifiedVia(verifiedVia);

        // 2. Create Organization in 'public' schema
        OrganizationEntity org = organizationRepository.findByTenantKey(reg.getTenantKey())
                .orElseGet(() -> OrganizationEntity.builder()
                        .id(UUID.randomUUID())
                        .tenantKey(reg.getTenantKey())
                        .tenantSchema(reg.getTenantSchema())
                        .name(reg.getOrganizationName())
                        .adminEmail(reg.getAdminEmail() != null ? reg.getAdminEmail().trim().toLowerCase() : null)
                        .industryType(reg.getIndustryType())
                        .isolationMode("SCHEMA_PER_TENANT")
                        .status("PROVISIONING")
                        .defaultTimezone(reg.getDefaultTimezone())
                        .defaultLanguage(reg.getDefaultLanguage())
                        .build());
        organizationRepository.save(org);

        paymentTx.setOrganizationId(org.getId());
        paymentRepository.save(paymentTx);

        reg.setOrganizationId(org.getId());
        reg.setStatus("PROVISIONING");
        registrationRepository.save(reg);

        // 3. Create Subscription in 'public' schema
        SubscriptionPlanEntity plan = planRepository.findById(reg.getPlanCode()).orElseThrow();
        Instant now = Instant.now();
        Instant periodEnd = "ANNUAL".equalsIgnoreCase(reg.getBillingCycle())
                ? now.plus(365, ChronoUnit.DAYS)
                : now.plus(30, ChronoUnit.DAYS);

        SubscriptionEntity subscription = SubscriptionEntity.builder()
                .id(UUID.randomUUID())
                .organizationId(org.getId())
                .planCode(plan.getPlanCode())
                .billingCycle(reg.getBillingCycle())
                .includedMonthlyCredits(plan.getIncludedMonthlyCredits())
                .aiMonthlyLimitCredits(plan.getIncludedMonthlyCredits())
                .maxAgentSeats(plan.getMaxAgentSeats())
                .entitlements(plan.getEntitlements())
                .status("ACTIVE")
                .currentPeriodStart(now)
                .currentPeriodEnd(periodEnd)
                .build();
        subscriptionRepository.save(subscription);

        // 4. Initialize CreditWallet & Double-Entry CreditLedgerEntries (PLAN_GRANT + optional TOP_UP_PURCHASE)
        java.math.BigDecimal planCredits = java.math.BigDecimal.valueOf(reg.getExpectedPlanCredits()).setScale(2);
        java.math.BigDecimal topUpCredits = java.math.BigDecimal.valueOf(reg.getExpectedTopUpCredits()).setScale(2);
        java.math.BigDecimal totalCredits = planCredits.add(topUpCredits);

        CreditWalletEntity wallet = CreditWalletEntity.builder()
                .id(UUID.randomUUID())
                .organizationId(org.getId())
                .availableCredits(totalCredits)
                .reservedCredits(java.math.BigDecimal.ZERO.setScale(2))
                .lifetimeGrantedCredits(totalCredits)
                .lifetimeConsumedCredits(java.math.BigDecimal.ZERO.setScale(2))
                .autoRechargeEnabled(reg.getAutoRechargeEnabled())
                .autoRechargeThreshold(java.math.BigDecimal.valueOf(reg.getAutoRechargeThreshold()).setScale(2))
                .autoRechargeAmount(java.math.BigDecimal.valueOf(reg.getAutoRechargeAmount()).setScale(2))
                .build();
        walletRepository.save(wallet);

        String planGrantKey = "onboard_plan_grant:" + registrationId;
        if (!ledgerRepository.existsByIdempotencyKey(planGrantKey)) {
            ledgerRepository.save(CreditLedgerEntryEntity.builder()
                    .id(UUID.randomUUID())
                    .walletId(wallet.getId())
                    .organizationId(org.getId())
                    .entryType("PLAN_GRANT")
                    .creditDelta(planCredits)
                    .balanceAfter(planCredits)
                    .usageCategory("SUBSCRIPTION_ALLOCATION")
                    .description("Initial " + plan.getDisplayName() + " monthly voice-minute credit grant")
                    .idempotencyKey(planGrantKey)
                    .traceId(traceId)
                    .build());
        }

        if (topUpCredits.compareTo(java.math.BigDecimal.ZERO) > 0) {
            String topUpKey = "onboard_topup:" + registrationId;
            if (!ledgerRepository.existsByIdempotencyKey(topUpKey)) {
                ledgerRepository.save(CreditLedgerEntryEntity.builder()
                        .id(UUID.randomUUID())
                        .walletId(wallet.getId())
                        .organizationId(org.getId())
                        .entryType("TOP_UP_PURCHASE")
                        .creditDelta(topUpCredits)
                        .balanceAfter(totalCredits)
                        .usageCategory("WALLET_TOP_UP")
                        .description("Initial voice-minute credit pack purchase (" + reg.getCreditPackCode() + ") via Razorpay " + razorpayPaymentId)
                        .idempotencyKey(topUpKey)
                        .traceId(traceId)
                        .build());
            }
        }

        // 5. Create Saga Log tracking entry
        TenantProvisioningSagaLogEntity sagaLog = TenantProvisioningSagaLogEntity.builder()
                .id(UUID.randomUUID())
                .registrationId(registrationId)
                .organizationId(org.getId())
                .tenantSchema(reg.getTenantSchema())
                .currentStep("STEP_1_PAYMENT_AND_WALLET_COMMITTED")
                .sagaStatus("IN_PROGRESS")
                .paymentAndWalletCommitted(true)
                .coreSchemaReady(false)
                .aiSchemaReady(false)
                .integrationSchemaReady(false)
                .retryCount(0)
                .build();
        return sagaLogRepository.save(sagaLog);
    }

    private TenantProvisioningSagaLogEntity compensateDataPlaneAndScheduleRetry(
            UUID registrationId,
            UUID sagaLogId,
            String tenantSchema,
            String traceId,
            String errorMessage) {
        RollbackTenantSchemaRequest rollbackReq = RollbackTenantSchemaRequest.builder()
                .organizationId(registrationId.toString())
                .tenantSchema(tenantSchema)
                .reason("Compensating rollback due to provisioning failure: " + errorMessage)
                .traceId(traceId)
                .build();

        // Reverse-order compensation across all 3 databases (Integration -> AI -> Core)
        downstreamGrpcClient.rollbackIntegrationTenantSchema(rollbackReq);
        downstreamGrpcClient.rollbackAiTenantSchema(rollbackReq);
        try {
            coreMigrationRunner.dropTenantSchemaOnRollback(tenantSchema);
        } catch (Exception dropEx) {
            log.error("Failed to drop core schema {} during compensation", tenantSchema, dropEx);
        }

        return transactionTemplate.execute(status -> {
            TenantProvisioningSagaLogEntity sagaLog = sagaLogRepository.findById(sagaLogId).orElseThrow();
            int nextRetryCount = sagaLog.getRetryCount() + 1;
            long backoffSeconds = Math.min(60L, (long) Math.pow(2, nextRetryCount) * 3L);

            sagaLog.setCurrentStep("COMPENSATED_AWAITING_RETRY");
            sagaLog.setSagaStatus("FAILED_RETRYABLE");
            sagaLog.setCoreSchemaReady(false);
            sagaLog.setAiSchemaReady(false);
            sagaLog.setIntegrationSchemaReady(false);
            sagaLog.setRetryCount(nextRetryCount);
            sagaLog.setLastError(errorMessage != null && errorMessage.length() > 450
                    ? errorMessage.substring(0, 450)
                    : errorMessage);
            sagaLog.setNextRetryAt(Instant.now().plusSeconds(backoffSeconds));

            OrganizationEntity org = organizationRepository.findById(sagaLog.getOrganizationId()).orElseThrow();
            org.setStatus("PROVISION_FAILED_RETRYABLE");
            organizationRepository.save(org);

            OnboardingRegistrationEntity reg = registrationRepository.findByIdForUpdate(registrationId).orElseThrow();
            reg.setStatus("PROVISION_FAILED_RETRYABLE");
            registrationRepository.save(reg);

            return sagaLogRepository.save(sagaLog);
        });
    }

    private void updateSagaStep(
            UUID sagaLogId,
            String currentStep,
            String status,
            boolean coreReady,
            boolean aiReady,
            boolean integrationReady,
            String error) {
        transactionTemplate.executeWithoutResult(tx -> {
            TenantProvisioningSagaLogEntity saga = sagaLogRepository.findById(sagaLogId).orElseThrow();
            saga.setCurrentStep(currentStep);
            saga.setSagaStatus(status);
            saga.setCoreSchemaReady(coreReady);
            saga.setAiSchemaReady(aiReady);
            saga.setIntegrationSchemaReady(integrationReady);
            saga.setLastError(error);
            sagaLogRepository.save(saga);
        });
    }

    private void seedCoreTenantIamAndSupportDefaults(OnboardingRegistrationEntity reg) {
        String schema = reg.getTenantSchema();
        Integer existingUsers = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + schema + "\".users WHERE LOWER(email) = ?",
                Integer.class,
                reg.getAdminEmail().toLowerCase());
        if (existingUsers != null && existingUsers > 0) {
            return;
        }

        // 1. Ensure Organization Roles exist (SRS Section 4.2)
        List<String[]> roles = List.of(
                new String[]{"ORG_ADMIN", "Organization Admin", "Full governance of tenant users, channels, billing & settings"},
                new String[]{"AI_CONFIG_ADMIN", "AI Configuration Admin", "Manage AI personas, guardrails, model routing & tool enablement"},
                new String[]{"INTEGRATION_ADMIN", "Integration Admin", "Configure Embedded SDK keys, REST mappings & Outbound Connectors"},
                new String[]{"KNOWLEDGE_MANAGER", "Knowledge Manager", "Upload, version, review & publish RAG knowledge documents"},
                new String[]{"SUPPORT_MANAGER", "Support Manager", "Configure support teams, queues, SLAs & business hours"},
                new String[]{"SUPERVISOR", "Supervisor", "Monitor live queues, voice escalations & approve HIGH-risk AI actions"},
                new String[]{"SUPPORT_AGENT", "Support Agent", "Handle assigned tickets, live chat/voice takeovers & customer issues"}
        );
        for (String[] r : roles) {
            jdbcTemplate.update(
                    "INSERT INTO \"" + schema + "\".roles (id, role_code, display_name, description) VALUES (?, ?, ?, ?) ON CONFLICT (role_code) DO NOTHING",
                    UUID.randomUUID(), r[0], r[1], r[2]);
        }

        // 2. Seed Initial ORG_ADMIN User inside tenant_<key>.users
        UUID adminUserId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".users (id, email, full_name, phone, password_hash, role_code, status) " +
                        "VALUES (?, ?, ?, ?, ?, 'ORG_ADMIN', 'ACTIVE') ON CONFLICT (email) DO NOTHING",
                adminUserId, reg.getAdminEmail().toLowerCase(), reg.getAdminFullName(),
                reg.getAdminPhone(), reg.getAdminPasswordHash());

        // 3. Seed Default Departments & Support Teams (idempotent)
        Integer existingDepts = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + schema + "\".departments", Integer.class);
        if (existingDepts == null || existingDepts == 0) {
            UUID defaultDeptId = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO \"" + schema + "\".departments (id, code, name, description, is_default) VALUES (?, 'GENERAL', 'General Customer Support', 'Primary omnichannel and voice support department', true) ON CONFLICT (code) DO NOTHING",
                    defaultDeptId);
            jdbcTemplate.update(
                    "INSERT INTO \"" + schema + "\".departments (id, code, name, description, is_default) VALUES (?, 'OPERATIONS', 'Operations & Order Workflows', 'Transactional workflow and SDK action exceptions', false) ON CONFLICT (code) DO NOTHING",
                    UUID.randomUUID());

            jdbcTemplate.update(
                    "INSERT INTO \"" + schema + "\".support_teams (id, department_id, name, routing_strategy) VALUES (?, ?, 'Tier-1 Omnichannel & Voice Queue', 'LEAST_LOADED')",
                    UUID.randomUUID(), defaultDeptId);
        }

        // 4. Seed Default SLA Policies (idempotent)
        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) VALUES (?, 'CRITICAL', 5, 60, true) ON CONFLICT (priority) DO NOTHING",
                UUID.randomUUID());
        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) VALUES (?, 'HIGH', 15, 240, true) ON CONFLICT (priority) DO NOTHING",
                UUID.randomUUID());
        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) VALUES (?, 'MEDIUM', 60, 720, true) ON CONFLICT (priority) DO NOTHING",
                UUID.randomUUID());
        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".sla_policies (id, priority, first_response_minutes, resolution_minutes, pause_on_waiting_customer) VALUES (?, 'LOW', 240, 2880, true) ON CONFLICT (priority) DO NOTHING",
                UUID.randomUUID());

        // 5. Write initial AuditLog entry inside tenant_<key>.audit_logs
        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".audit_logs (id, actor_id, actor_role, action_type, target_resource, outcome, trace_id, details) " +
                        "VALUES (?, ?, 'ORG_ADMIN', 'TENANT_INFRASTRUCTURE_INITIALIZED', ?, 'SUCCEEDED', ?, ?)",
                UUID.randomUUID(), adminUserId.toString(), schema, MDC.get("traceId"),
                "Initialized isolated tenant schema, RBAC roles, SLA policies, and ORG_ADMIN account.");
    }
}
