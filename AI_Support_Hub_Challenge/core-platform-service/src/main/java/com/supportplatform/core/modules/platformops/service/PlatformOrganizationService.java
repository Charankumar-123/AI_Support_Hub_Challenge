package com.supportplatform.core.modules.platformops.service;

import com.supportplatform.core.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.global.security.TenantUserStatusCache;
import com.supportplatform.core.global.util.TenantIdentifierValidator;
import com.supportplatform.core.modules.billing.entity.CreditLedgerEntryEntity;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionPlanEntity;
import com.supportplatform.core.modules.billing.entity.TenantMonthlyUsageEntity;
import com.supportplatform.core.modules.billing.repository.CreditLedgerEntryRepository;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionPlanRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.billing.service.TenantUsageAndQuotaService;
import com.supportplatform.core.modules.iam.repository.RefreshTokenRepository;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.OrganizationDetailDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.OrganizationSummaryDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.OrganizationUsageSummaryDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.RegisterOrganizationRequestDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.UpdateOrganizationSubscriptionRequestDto;
import com.supportplatform.core.modules.platformops.dto.request.UpdateTenantStatusRequestDto;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService.IssuedInvitation;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantAdminInvitationEntity;
import com.supportplatform.core.modules.tenant.interservice.client.DownstreamSchemaProvisioningGrpcClient;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantAdminInvitationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import com.supportplatform.core.modules.tenant.entity.TenantProvisioningSagaLogEntity;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Phase 1 Organization Lifecycle Management Service for Platform Control Plane:
 * Handles organization registration, 3-DB schema provisioning, initial Tenant Admin invitations,
 * ACTIVE/SUSPENDED/DEACTIVATED transitions, and subscription/seat/AI limit assignments.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PlatformOrganizationService {

    private final OrganizationRepository organizationRepository;
    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final CreditWalletRepository creditWalletRepository;
    private final CreditLedgerEntryRepository ledgerRepository;
    private final TenantAdminInvitationRepository invitationRepository;
    private final TenantProvisioningSagaLogRepository sagaLogRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TenantFlywayMigrationRunner coreMigrationRunner;
    private final DownstreamSchemaProvisioningGrpcClient downstreamGrpcClient;
    private final TenantAdminInvitationService invitationService;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TenantUsageAndQuotaService usageQuotaService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TenantUserStatusCache userStatusCache;

    public OrganizationDetailDto registerOrganization(
            AuthenticatedUserPrincipal actor,
            RegisterOrganizationRequestDto req) {
        String normalizedEmail = req.getAdminEmail().trim().toLowerCase();
        String tenantKey = resolveUniqueTenantKey(req.getTenantKey(), req.getOrganizationName());
        String tenantSchema = TenantIdentifierValidator.toTenantSchemaName(tenantKey);

        if (organizationRepository.existsByTenantKey(tenantKey)) {
            throw new ApiException("Tenant key '" + tenantKey + "' already exists.", HttpStatus.CONFLICT);
        }

        SubscriptionPlanEntity plan = planRepository.findById(req.getPlanCode().trim().toUpperCase())
                .orElseThrow(() -> new ApiException("Unknown subscription plan: " + req.getPlanCode(), HttpStatus.BAD_REQUEST));

        String billingCycle = req.getBillingCycle() != null && "ANNUAL".equalsIgnoreCase(req.getBillingCycle())
                ? "ANNUAL"
                : "MONTHLY";
        int maxSeats = req.getMaxAgentSeats() != null ? req.getMaxAgentSeats() : plan.getMaxAgentSeats();
        long aiLimit = req.getAiMonthlyLimitCredits() != null ? req.getAiMonthlyLimitCredits() : plan.getIncludedMonthlyCredits();
        String industry = normalizeOrDefault(req.getIndustryType(), "ECOMMERCE").toUpperCase();
        String timezone = normalizeOrDefault(req.getDefaultTimezone(), "Asia/Kolkata");
        String language = normalizeOrDefault(req.getDefaultLanguage(), "en").toLowerCase();
        String traceId = MDC.get("traceId") != null ? MDC.get("traceId") : UUID.randomUUID().toString().replace("-", "");

        UUID orgId = UUID.randomUUID();
        UUID subId = UUID.randomUUID();
        boolean hasPassword = req.getInitialPassword() != null && !req.getInitialPassword().isBlank();
        String initialUserStatus = hasPassword ? "ACTIVE" : "PENDING_INVITE";
        String initialPasswordHash = passwordEncoder.encode(
                hasPassword ? req.getInitialPassword() : UUID.randomUUID() + "!Init#2026");

        // Phase A: Persist PROVISIONING organization, subscription, wallet, and invitation record
        IssuedInvitation issuedInvite = transactionTemplate.execute(tx -> {
            Instant now = Instant.now();
            Instant periodEnd = "ANNUAL".equals(billingCycle)
                    ? now.plus(365, ChronoUnit.DAYS)
                    : now.plus(30, ChronoUnit.DAYS);

            OrganizationEntity org = organizationRepository.save(OrganizationEntity.builder()
                    .id(orgId)
                    .tenantKey(tenantKey)
                    .tenantSchema(tenantSchema)
                    .name(req.getOrganizationName().trim())
                    .adminEmail(normalizedEmail)
                    .industryType(industry)
                    .isolationMode("SCHEMA_PER_TENANT")
                    .status("PROVISIONING")
                    .defaultTimezone(timezone)
                    .defaultLanguage(language)
                    .build());

            subscriptionRepository.save(SubscriptionEntity.builder()
                    .id(subId)
                    .organizationId(org.getId())
                    .planCode(plan.getPlanCode())
                    .billingCycle(billingCycle)
                    .includedMonthlyCredits(aiLimit)
                    .aiMonthlyLimitCredits(aiLimit)
                    .maxAgentSeats(maxSeats)
                    .monthlyConversationLimit(defaultConversationLimit(plan.getPlanCode()))
                    .monthlyVoiceMinutesLimit(defaultVoiceLimit(plan.getPlanCode()))
                    .monthlyWhatsappLimit(defaultMessageLimit(plan.getPlanCode()))
                    .monthlyEmailLimit(defaultMessageLimit(plan.getPlanCode()))
                    .storageLimitMb(defaultStorageLimitMb(plan.getPlanCode()))
                    .entitlements(plan.getEntitlements())
                    .status("ACTIVE")
                    .currentPeriodStart(now)
                    .currentPeriodEnd(periodEnd)
                    .build());

            BigDecimal initialCredits = BigDecimal.valueOf(aiLimit).setScale(2, RoundingMode.HALF_UP);
            CreditWalletEntity wallet = creditWalletRepository.save(CreditWalletEntity.builder()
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

            ledgerRepository.save(CreditLedgerEntryEntity.builder()
                    .id(UUID.randomUUID())
                    .walletId(wallet.getId())
                    .organizationId(org.getId())
                    .entryType("PLAN_GRANT")
                    .creditDelta(initialCredits)
                    .balanceAfter(initialCredits)
                    .usageCategory("SUBSCRIPTION_ALLOCATION")
                    .description("Platform onboarding initial credit grant for " + plan.getDisplayName())
                    .idempotencyKey("platform_org_grant:" + org.getId())
                    .traceId(traceId)
                    .build());

            return invitationService.createOrReplaceInvitation(
                    org,
                    normalizedEmail,
                    req.getAdminFullName(),
                    req.getAdminPhone(),
                    actor != null ? actor.getUserId() : null);
        });

        // Phase B: Execute 3-Database Schema Provisioning & Seed Tenant IAM Defaults
        boolean aiReady = false;
        boolean integrationReady = false;
        try {
            coreMigrationRunner.provisionAndMigrateTenantSchema(tenantSchema);
            seedTenantDefaultsAndAdminUser(
                    tenantSchema,
                    normalizedEmail,
                    req.getAdminFullName().trim(),
                    req.getAdminPhone(),
                    initialPasswordHash,
                    initialUserStatus,
                    actor);

            ProvisionTenantSchemaRequest grpcReq = ProvisionTenantSchemaRequest.builder()
                    .organizationId(orgId.toString())
                    .tenantKey(tenantKey)
                    .tenantSchema(tenantSchema)
                    .organizationName(req.getOrganizationName().trim())
                    .industryType(industry)
                    .defaultTimezone(timezone)
                    .defaultLanguage(language)
                    .traceId(traceId)
                    .build();

            downstreamGrpcClient.provisionAiTenantSchema(grpcReq);
            aiReady = true;
            downstreamGrpcClient.provisionIntegrationTenantSchema(grpcReq);
            integrationReady = true;

            // Phase C: Activate Organization ONLY after all schemas & initial admin setup succeed
            boolean finalAiReady = aiReady;
            boolean finalIntegrationReady = integrationReady;
            transactionTemplate.executeWithoutResult(tx -> {
                OrganizationEntity org = organizationRepository.findById(orgId).orElseThrow();
                org.setStatus("ACTIVE");
                organizationRepository.save(org);
            });

            log.info("Platform Admin registered & provisioned organization: orgId={}, tenantKey={}, schema={}, aiReady={}, integrationReady={}",
                    orgId, tenantKey, tenantSchema, finalAiReady, finalIntegrationReady);

            OrganizationDetailDto dto = buildOrganizationDetail(organizationRepository.findById(orgId).orElseThrow());
            if (issuedInvite != null) {
                dto.setInvitationToken(issuedInvite.rawToken());
                dto.setInvitationUrl("/accept-invite?token=" + issuedInvite.rawToken());
            }
            dto.setCoreSchemaReady(true);
            dto.setAiSchemaReady(aiReady);
            dto.setIntegrationSchemaReady(integrationReady);
            return dto;
        } catch (Exception ex) {
            log.error("Organization registration failed during schema provisioning for tenantSchema={}; rolling back", tenantSchema, ex);
            compensateFailedProvisioning(orgId, tenantSchema, traceId, ex.getMessage());
            throw new ApiException(
                    "Tenant provisioning failed before activation; changes were rolled back safely (" + ex.getMessage() + ").",
                    HttpStatus.BAD_GATEWAY);
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<OrganizationSummaryDto> listOrganizations(String status, String search, int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<OrganizationEntity> orgPage = (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status))
                ? organizationRepository.findByStatusIgnoreCase(status.trim(), pageable)
                : organizationRepository.findAll(pageable);

        List<UUID> orgIds = orgPage.getContent().stream().map(OrganizationEntity::getId).toList();
        Map<UUID, SubscriptionEntity> subsByOrg = orgIds.isEmpty()
                ? Map.of()
                : subscriptionRepository.findByOrganizationIdIn(orgIds).stream()
                        .collect(Collectors.toMap(SubscriptionEntity::getOrganizationId, Function.identity(), (a, b) -> a));
        Map<UUID, CreditWalletEntity> walletsByOrg = orgIds.isEmpty()
                ? Map.of()
                : creditWalletRepository.findByOrganizationIdIn(orgIds).stream()
                        .collect(Collectors.toMap(CreditWalletEntity::getOrganizationId, Function.identity(), (a, b) -> a));

        String q = search != null ? search.trim().toLowerCase() : "";
        List<OrganizationSummaryDto> items = orgPage.getContent().stream()
                .filter(org -> q.isEmpty()
                        || org.getName().toLowerCase().contains(q)
                        || org.getTenantKey().toLowerCase().contains(q)
                        || (org.getAdminEmail() != null && org.getAdminEmail().toLowerCase().contains(q)))
                .map(org -> toSummaryDto(org, subsByOrg.get(org.getId()), walletsByOrg.get(org.getId())))
                .toList();

        return PagedResponse.of(orgPage, items);
    }

    @Transactional(readOnly = true)
    public OrganizationDetailDto getOrganizationDetail(UUID organizationId) {
        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        return buildOrganizationDetail(org);
    }

    @Transactional
    public OrganizationDetailDto updateOrganizationStatus(UUID organizationId, UpdateTenantStatusRequestDto req) {
        String normalized = req.getStatus() != null ? req.getStatus().trim().toUpperCase() : "";
        if (!"ACTIVE".equals(normalized) && !"SUSPENDED".equals(normalized) && !"DEACTIVATED".equals(normalized)) {
            throw new ApiException("Tenant status must be ACTIVE, SUSPENDED, or DEACTIVATED.", HttpStatus.BAD_REQUEST);
        }

        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));

        if ("ACTIVE".equals(normalized)) {
            boolean hasSub = subscriptionRepository.findByOrganizationId(org.getId()).isPresent();
            if (!hasSub) {
                throw new ApiException("Cannot activate organization without a configured subscription.", HttpStatus.CONFLICT);
            }
            org.setSuspendedReason(null);
            org.setDeactivatedAt(null);
        } else if ("SUSPENDED".equals(normalized)) {
            org.setSuspendedReason(req.getReason() != null && !req.getReason().isBlank() ? req.getReason().trim() : null);
            refreshTokenRepository.revokeAllForOrganization(org.getId(), Instant.now());
        } else {
            org.setSuspendedReason(req.getReason() != null && !req.getReason().isBlank() ? req.getReason().trim() : "Deactivated by Platform Admin");
            org.setDeactivatedAt(Instant.now());
            refreshTokenRepository.revokeAllForOrganization(org.getId(), Instant.now());
        }

        org.setStatus(normalized);
        organizationRepository.save(org);
        if (userStatusCache != null) {
            userStatusCache.evictOrganization(org.getId());
        }
        log.info("Updated organization lifecycle status: orgId={}, tenantKey={}, status={}",
                org.getId(), org.getTenantKey(), normalized);
        return buildOrganizationDetail(org);
    }

    @Transactional
    public OrganizationDetailDto updateOrganizationSubscription(
            UUID organizationId,
            UpdateOrganizationSubscriptionRequestDto req) {
        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));

        SubscriptionPlanEntity plan = planRepository.findById(req.getPlanCode().trim().toUpperCase())
                .orElseThrow(() -> new ApiException("Unknown subscription plan: " + req.getPlanCode(), HttpStatus.BAD_REQUEST));

        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId())
                .orElseThrow(() -> new ApiException("Subscription record not found for organization.", HttpStatus.NOT_FOUND));

        String billingCycle = (req.getBillingCycle() != null && "ANNUAL".equalsIgnoreCase(req.getBillingCycle()))
                ? "ANNUAL"
                : "MONTHLY";

        long previousLimit = sub.getAiMonthlyLimitCredits() != null
                ? sub.getAiMonthlyLimitCredits()
                : (sub.getIncludedMonthlyCredits() != null ? sub.getIncludedMonthlyCredits() : 0L);

        sub.setPlanCode(plan.getPlanCode());
        sub.setBillingCycle(billingCycle);
        sub.setMaxAgentSeats(req.getMaxAgentSeats());
        sub.setAiMonthlyLimitCredits(req.getAiMonthlyLimitCredits());
        sub.setIncludedMonthlyCredits(req.getAiMonthlyLimitCredits());
        if (req.getMonthlyConversationLimit() != null) {
            sub.setMonthlyConversationLimit(req.getMonthlyConversationLimit());
        }
        if (req.getMonthlyVoiceMinutesLimit() != null) {
            sub.setMonthlyVoiceMinutesLimit(req.getMonthlyVoiceMinutesLimit());
        }
        if (req.getMonthlyWhatsappLimit() != null) {
            sub.setMonthlyWhatsappLimit(req.getMonthlyWhatsappLimit());
        }
        if (req.getMonthlyEmailLimit() != null) {
            sub.setMonthlyEmailLimit(req.getMonthlyEmailLimit());
        }
        if (req.getStorageLimitMb() != null) {
            sub.setStorageLimitMb(req.getStorageLimitMb());
        }
        sub.setEntitlements(plan.getEntitlements());
        subscriptionRepository.save(sub);

        CreditWalletEntity wallet = creditWalletRepository.findByOrganizationIdForUpdate(org.getId()).orElse(null);
        if (wallet != null) {
            boolean syncWallet = Boolean.TRUE.equals(req.getSyncWalletToLimit());
            long deltaCredits = req.getAiMonthlyLimitCredits() - previousLimit;
            if (syncWallet) {
                BigDecimal target = BigDecimal.valueOf(req.getAiMonthlyLimitCredits()).setScale(2, RoundingMode.HALF_UP);
                BigDecimal adjustment = target.subtract(wallet.getAvailableCredits()).setScale(2, RoundingMode.HALF_UP);
                if (adjustment.compareTo(BigDecimal.ZERO) != 0) {
                    wallet.setAvailableCredits(target);
                    if (adjustment.compareTo(BigDecimal.ZERO) > 0) {
                        wallet.setLifetimeGrantedCredits(wallet.getLifetimeGrantedCredits().add(adjustment));
                    }
                    creditWalletRepository.save(wallet);
                    recordLimitAdjustmentLedger(wallet, org.getId(), adjustment, target,
                            "Platform Admin synced AI usage quota for " + plan.getPlanCode());
                }
            } else if (deltaCredits > 0) {
                BigDecimal bonus = BigDecimal.valueOf(deltaCredits).setScale(2, RoundingMode.HALF_UP);
                BigDecimal newBalance = wallet.getAvailableCredits().add(bonus).setScale(2, RoundingMode.HALF_UP);
                wallet.setAvailableCredits(newBalance);
                wallet.setLifetimeGrantedCredits(wallet.getLifetimeGrantedCredits().add(bonus));
                creditWalletRepository.save(wallet);
                recordLimitAdjustmentLedger(wallet, org.getId(), bonus, newBalance,
                        "Platform Admin increased AI monthly limit (" + previousLimit + " -> " + req.getAiMonthlyLimitCredits() + ")");
            }
        }

        log.info("Updated organization subscription & limits: orgId={}, plan={}, seats={}, aiLimit={}",
                org.getId(), plan.getPlanCode(), req.getMaxAgentSeats(), req.getAiMonthlyLimitCredits());
        return buildOrganizationDetail(org);
    }

    @Transactional
    public OrganizationDetailDto resendAdminInvitation(UUID organizationId, AuthenticatedUserPrincipal actor) {
        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equalsIgnoreCase(org.getStatus())) {
            throw new ApiException("Organization must be ACTIVE before sending Tenant Admin invitations.", HttpStatus.CONFLICT);
        }
        String email = org.getAdminEmail();
        if (email == null || email.isBlank()) {
            email = invitationRepository.findFirstByOrganizationIdOrderByCreatedAtDesc(org.getId())
                    .map(TenantAdminInvitationEntity::getEmail)
                    .orElseThrow(() -> new ApiException("No admin email recorded for this organization.", HttpStatus.BAD_REQUEST));
        }
        String fullName = invitationRepository.findFirstByOrganizationIdOrderByCreatedAtDesc(org.getId())
                .map(TenantAdminInvitationEntity::getFullName)
                .orElse(org.getName() + " Admin");

        IssuedInvitation issued = invitationService.createOrReplaceInvitation(
                org, email, fullName, null, actor != null ? actor.getUserId() : null);
        OrganizationDetailDto dto = buildOrganizationDetail(org);
        dto.setInvitationToken(issued.rawToken());
        dto.setInvitationUrl("/accept-invite?token=" + issued.rawToken());
        return dto;
    }

    private void recordLimitAdjustmentLedger(
            CreditWalletEntity wallet,
            UUID orgId,
            BigDecimal delta,
            BigDecimal balanceAfter,
            String description) {
        ledgerRepository.save(CreditLedgerEntryEntity.builder()
                .id(UUID.randomUUID())
                .walletId(wallet.getId())
                .organizationId(orgId)
                .entryType(delta.compareTo(BigDecimal.ZERO) >= 0 ? "ADMIN_GRANT" : "ADMIN_ADJUSTMENT")
                .creditDelta(delta)
                .balanceAfter(balanceAfter)
                .usageCategory("PLAN_QUOTA_UPDATE")
                .description(description)
                .idempotencyKey("platform_sub_adj:" + orgId + ":" + UUID.randomUUID())
                .traceId(MDC.get("traceId"))
                .build());
    }

    private void compensateFailedProvisioning(UUID orgId, String tenantSchema, String traceId, String message) {
        RollbackTenantSchemaRequest rollbackReq = RollbackTenantSchemaRequest.builder()
                .organizationId(orgId.toString())
                .tenantSchema(tenantSchema)
                .reason("Platform registration provisioning rollback: " + message)
                .traceId(traceId)
                .build();
        try {
            downstreamGrpcClient.rollbackIntegrationTenantSchema(rollbackReq);
            downstreamGrpcClient.rollbackAiTenantSchema(rollbackReq);
            coreMigrationRunner.dropTenantSchemaOnRollback(tenantSchema);
        } catch (Exception rollbackEx) {
            log.error("Rollback cleanup encountered error for schema={}", tenantSchema, rollbackEx);
        }
        transactionTemplate.executeWithoutResult(tx -> {
            organizationRepository.findById(orgId).ifPresent(org -> {
                org.setStatus("PROVISION_FAILED");
                org.setSuspendedReason(message != null && message.length() > 280 ? message.substring(0, 280) : message);
                organizationRepository.save(org);
            });
        });
    }

    private void seedTenantDefaultsAndAdminUser(
            String schema,
            String adminEmail,
            String adminFullName,
            String adminPhone,
            String passwordHash,
            String userStatus,
            AuthenticatedUserPrincipal actor) {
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

        UUID adminUserId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".users (id, email, full_name, phone, password_hash, role_code, status) " +
                        "VALUES (?, ?, ?, ?, ?, 'ORG_ADMIN', ?) ON CONFLICT (email) DO NOTHING",
                adminUserId, adminEmail, adminFullName, adminPhone, passwordHash, userStatus);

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

        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".audit_logs (id, actor_id, actor_role, action_type, target_resource, outcome, trace_id, details) " +
                        "VALUES (?, ?, 'PLATFORM_ADMIN', 'PLATFORM_ORGANIZATION_PROVISIONED', ?, 'SUCCEEDED', ?, ?)",
                UUID.randomUUID(),
                actor != null ? actor.getUserId().toString() : "PLATFORM_SYSTEM",
                schema,
                MDC.get("traceId"),
                "Provisioned schema, RBAC roles, SLAs, and initial ORG_ADMIN user (" + userStatus + ").");
    }

    private String resolveUniqueTenantKey(String requestedKey, String organizationName) {
        if (requestedKey != null && !requestedKey.isBlank()) {
            return TenantIdentifierValidator.normalizeAndValidateTenantKey(requestedKey);
        }
        String base = organizationName.trim().toLowerCase()
                .replace("-", "")
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (base.isEmpty() || !Character.isLetter(base.charAt(0))) {
            base = "org_" + base;
        }
        if (base.length() < 3) {
            base = (base + "_org").substring(0, 6);
        }
        if (base.length() > 26) {
            base = base.substring(0, 26).replaceAll("_+$", "");
        }
        String candidate = base;
        for (int suffix = 1; suffix <= 50; suffix++) {
            String normalized = TenantIdentifierValidator.normalizeAndValidateTenantKey(candidate);
            if (!organizationRepository.existsByTenantKey(normalized)) {
                return normalized;
            }
            String nextSuffix = "_" + suffix;
            int maxBaseLen = 30 - nextSuffix.length();
            candidate = (base.length() > maxBaseLen ? base.substring(0, maxBaseLen) : base) + nextSuffix;
        }
        throw new ApiException("Unable to allocate a unique tenant key; please provide an explicit key.", HttpStatus.CONFLICT);
    }

    private OrganizationSummaryDto toSummaryDto(
            OrganizationEntity org,
            SubscriptionEntity sub,
            CreditWalletEntity wallet) {
        return OrganizationSummaryDto.builder()
                .organizationId(org.getId())
                .organizationName(org.getName())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .adminEmail(org.getAdminEmail())
                .industryType(org.getIndustryType())
                .status(org.getStatus())
                .subscriptionId(sub != null ? sub.getId() : null)
                .planCode(sub != null ? sub.getPlanCode() : "N/A")
                .billingCycle(sub != null ? sub.getBillingCycle() : "N/A")
                .maxAgentSeats(sub != null ? sub.getMaxAgentSeats() : 0)
                .aiUsageLimitCredits(sub != null && sub.getAiMonthlyLimitCredits() != null
                        ? sub.getAiMonthlyLimitCredits()
                        : (sub != null ? sub.getIncludedMonthlyCredits() : 0L))
                .availableCredits(wallet != null ? wallet.getAvailableCredits() : BigDecimal.ZERO)
                .consumedCredits(wallet != null ? wallet.getLifetimeConsumedCredits() : BigDecimal.ZERO)
                .createdAtUtc(org.getCreatedAt() != null ? org.getCreatedAt().toString() : null)
                .build();
    }

    private OrganizationDetailDto buildOrganizationDetail(OrganizationEntity org) {
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId()).orElse(null);
        CreditWalletEntity wallet = creditWalletRepository.findByOrganizationId(org.getId()).orElse(null);
        TenantProvisioningSagaLogEntity saga = sagaLogRepository.findByOrganizationId(org.getId()).orElse(null);
        TenantAdminInvitationEntity latestInvite = invitationRepository
                .findFirstByOrganizationIdOrderByCreatedAtDesc(org.getId())
                .orElse(null);

        int activeStaffCount = countActiveStaffInTenantSchema(org.getTenantSchema());
        List<String> entitlements = sub != null && sub.getEntitlements() != null
                ? Arrays.stream(sub.getEntitlements().split(",")).map(String::trim).filter(s -> !s.isBlank()).toList()
                : List.of();

        return OrganizationDetailDto.builder()
                .organizationId(org.getId())
                .organizationName(org.getName())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .adminEmail(org.getAdminEmail() != null
                        ? org.getAdminEmail()
                        : (latestInvite != null ? latestInvite.getEmail() : null))
                .industryType(org.getIndustryType())
                .isolationMode(org.getIsolationMode())
                .status(org.getStatus())
                .suspendedReason(org.getSuspendedReason())
                .deactivatedAtUtc(org.getDeactivatedAt() != null ? org.getDeactivatedAt().toString() : null)
                .defaultTimezone(org.getDefaultTimezone())
                .defaultLanguage(org.getDefaultLanguage())
                .subscriptionId(sub != null ? sub.getId() : null)
                .planCode(sub != null ? sub.getPlanCode() : "N/A")
                .billingCycle(sub != null ? sub.getBillingCycle() : "N/A")
                .subscriptionStatus(sub != null ? sub.getStatus() : "NONE")
                .maxAgentSeats(sub != null ? sub.getMaxAgentSeats() : 0)
                .aiUsageLimitCredits(sub != null && sub.getAiMonthlyLimitCredits() != null
                        ? sub.getAiMonthlyLimitCredits()
                        : (sub != null ? sub.getIncludedMonthlyCredits() : 0L))
                .includedMonthlyCredits(sub != null ? sub.getIncludedMonthlyCredits() : 0L)
                .monthlyConversationLimit(sub != null && sub.getMonthlyConversationLimit() != null ? sub.getMonthlyConversationLimit() : 1000L)
                .monthlyVoiceMinutesLimit(sub != null && sub.getMonthlyVoiceMinutesLimit() != null ? sub.getMonthlyVoiceMinutesLimit() : 500)
                .monthlyWhatsappLimit(sub != null && sub.getMonthlyWhatsappLimit() != null ? sub.getMonthlyWhatsappLimit() : 5000L)
                .monthlyEmailLimit(sub != null && sub.getMonthlyEmailLimit() != null ? sub.getMonthlyEmailLimit() : 5000L)
                .storageLimitMb(sub != null && sub.getStorageLimitMb() != null ? sub.getStorageLimitMb() : 2048L)
                .entitlements(entitlements)
                .currentPeriodEndUtc(sub != null && sub.getCurrentPeriodEnd() != null ? sub.getCurrentPeriodEnd().toString() : null)
                .availableCredits(wallet != null ? wallet.getAvailableCredits() : BigDecimal.ZERO)
                .reservedCredits(wallet != null ? wallet.getReservedCredits() : BigDecimal.ZERO)
                .consumedCredits(wallet != null ? wallet.getLifetimeConsumedCredits() : BigDecimal.ZERO)
                .activeStaffCount(activeStaffCount)
                .coreSchemaReady(saga != null ? Boolean.TRUE.equals(saga.getCoreSchemaReady()) : "ACTIVE".equalsIgnoreCase(org.getStatus()))
                .aiSchemaReady(saga != null ? Boolean.TRUE.equals(saga.getAiSchemaReady()) : "ACTIVE".equalsIgnoreCase(org.getStatus()))
                .integrationSchemaReady(saga != null ? Boolean.TRUE.equals(saga.getIntegrationSchemaReady()) : "ACTIVE".equalsIgnoreCase(org.getStatus()))
                .latestInvitationStatus(latestInvite != null ? latestInvite.getStatus() : null)
                .latestInvitationEmail(latestInvite != null ? latestInvite.getEmail() : null)
                .invitationExpiresAtUtc(latestInvite != null && latestInvite.getExpiresAt() != null
                        ? latestInvite.getExpiresAt().toString()
                        : null)
                .createdAtUtc(org.getCreatedAt() != null ? org.getCreatedAt().toString() : null)
                .updatedAtUtc(org.getUpdatedAt() != null ? org.getUpdatedAt().toString() : null)
                .build();
    }

    @Transactional
    public OrganizationUsageSummaryDto getOrganizationUsage(UUID organizationId) {
        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId())
                .orElseThrow(() -> new ApiException("Subscription not found.", HttpStatus.NOT_FOUND));
        CreditWalletEntity wallet = creditWalletRepository.findByOrganizationId(org.getId()).orElse(null);
        TenantMonthlyUsageEntity usage = usageQuotaService != null
                ? usageQuotaService.getOrCreateCurrentMonthUsage(org.getId())
                : TenantMonthlyUsageEntity.builder()
                        .usageMonth(TenantUsageAndQuotaService.currentMonthKey())
                        .build();

        return OrganizationUsageSummaryDto.builder()
                .organizationId(org.getId())
                .organizationName(org.getName())
                .tenantKey(org.getTenantKey())
                .usageMonth(usage.getUsageMonth())
                .planCode(sub.getPlanCode())
                .billingCycle(sub.getBillingCycle())
                .activeAgents(countActiveStaffInTenantSchema(org.getTenantSchema()))
                .maxAgentSeats(sub.getMaxAgentSeats() != null ? sub.getMaxAgentSeats() : 5)
                .conversationsUsed(usage.getConversationsCount() != null ? usage.getConversationsCount() : 0L)
                .monthlyConversationLimit(sub.getMonthlyConversationLimit() != null ? sub.getMonthlyConversationLimit() : 1000L)
                .aiTurnsUsed(usage.getAiTurnsCount() != null ? usage.getAiTurnsCount() : 0L)
                .aiTokensUsed(usage.getAiTokensUsed() != null ? usage.getAiTokensUsed() : 0L)
                .aiMonthlyLimitCredits(sub.getAiMonthlyLimitCredits() != null ? sub.getAiMonthlyLimitCredits() : 10000L)
                .availableCredits(wallet != null ? wallet.getAvailableCredits() : BigDecimal.ZERO)
                .consumedCredits(wallet != null ? wallet.getLifetimeConsumedCredits() : BigDecimal.ZERO)
                .voiceSecondsUsed(usage.getVoiceSecondsUsed() != null ? usage.getVoiceSecondsUsed() : 0L)
                .monthlyVoiceMinutesLimit(sub.getMonthlyVoiceMinutesLimit() != null ? sub.getMonthlyVoiceMinutesLimit() : 500)
                .whatsappMessagesUsed(usage.getWhatsappMessagesCount() != null ? usage.getWhatsappMessagesCount() : 0L)
                .monthlyWhatsappLimit(sub.getMonthlyWhatsappLimit() != null ? sub.getMonthlyWhatsappLimit() : 5000L)
                .emailMessagesUsed(usage.getEmailMessagesCount() != null ? usage.getEmailMessagesCount() : 0L)
                .monthlyEmailLimit(sub.getMonthlyEmailLimit() != null ? sub.getMonthlyEmailLimit() : 5000L)
                .storageBytesUsed(usage.getStorageBytesUsed() != null ? usage.getStorageBytesUsed() : 0L)
                .storageLimitMb(sub.getStorageLimitMb() != null ? sub.getStorageLimitMb() : 2048L)
                .currentPeriodEndUtc(sub.getCurrentPeriodEnd() != null ? sub.getCurrentPeriodEnd().toString() : null)
                .build();
    }

    private int countActiveStaffInTenantSchema(String tenantSchema) {
        try {
            TenantIdentifierValidator.assertValidTenantSchemaName(tenantSchema);
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(1) FROM \"" + tenantSchema + "\".users WHERE status = 'ACTIVE'",
                    Integer.class);
            return count != null ? count : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private String normalizeOrDefault(String value, String fallback) {
        return value != null && !value.isBlank() ? value.trim() : fallback;
    }

    private long defaultConversationLimit(String planCode) {
        return switch (planCode.toUpperCase()) {
            case "ENTERPRISE" -> 100000L;
            case "GROWTH" -> 10000L;
            default -> 1000L;
        };
    }

    private int defaultVoiceLimit(String planCode) {
        return switch (planCode.toUpperCase()) {
            case "ENTERPRISE" -> 5000;
            case "GROWTH" -> 1000;
            default -> 250;
        };
    }

    private long defaultMessageLimit(String planCode) {
        return switch (planCode.toUpperCase()) {
            case "ENTERPRISE" -> 50000L;
            case "GROWTH" -> 10000L;
            default -> 1500L;
        };
    }

    private long defaultStorageLimitMb(String planCode) {
        return switch (planCode.toUpperCase()) {
            case "ENTERPRISE" -> 51200L;
            case "GROWTH" -> 10240L;
            default -> 2048L;
        };
    }
}
