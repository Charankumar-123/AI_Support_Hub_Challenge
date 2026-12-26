package com.supportplatform.core.modules.platformops;

import com.supportplatform.core.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.billing.entity.CreditLedgerEntryEntity;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionPlanEntity;
import com.supportplatform.core.modules.billing.repository.CreditLedgerEntryRepository;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionPlanRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.repository.RefreshTokenRepository;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.OrganizationDetailDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.RegisterOrganizationRequestDto;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.UpdateOrganizationSubscriptionRequestDto;
import com.supportplatform.core.modules.platformops.dto.request.UpdateTenantStatusRequestDto;
import com.supportplatform.core.modules.platformops.service.PlatformOrganizationService;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService.IssuedInvitation;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantAdminInvitationEntity;
import com.supportplatform.core.modules.tenant.interservice.client.DownstreamSchemaProvisioningGrpcClient;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantAdminInvitationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Phase1OrganizationLifecycleTest {

    @Mock private OrganizationRepository organizationRepository;
    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private CreditWalletRepository creditWalletRepository;
    @Mock private CreditLedgerEntryRepository ledgerRepository;
    @Mock private TenantAdminInvitationRepository invitationRepository;
    @Mock private TenantProvisioningSagaLogRepository sagaLogRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private TenantFlywayMigrationRunner coreMigrationRunner;
    @Mock private DownstreamSchemaProvisioningGrpcClient downstreamGrpcClient;
    @Mock private TenantAdminInvitationService invitationService;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private TransactionTemplate transactionTemplate;

    private PlatformOrganizationService service;
    private AuthenticatedUserPrincipal platformAdmin;

    @BeforeEach
    void setUp() {
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        service = new PlatformOrganizationService(
                organizationRepository,
                planRepository,
                subscriptionRepository,
                creditWalletRepository,
                ledgerRepository,
                invitationRepository,
                sagaLogRepository,
                refreshTokenRepository,
                coreMigrationRunner,
                downstreamGrpcClient,
                invitationService,
                encoder,
                jdbcTemplate,
                transactionTemplate);

        platformAdmin = AuthenticatedUserPrincipal.builder()
                .userId(UUID.randomUUID())
                .userScope("PLATFORM")
                .email("superadmin@edesk.io")
                .fullName("Platform Super Admin")
                .roles(List.of("PLATFORM_SUPER_ADMIN"))
                .build();

        lenient().when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(org.mockito.Mockito.mock(TransactionStatus.class));
        });
        lenient().doAnswer(inv -> {
            java.util.function.Consumer<TransactionStatus> cb = inv.getArgument(0);
            cb.accept(org.mockito.Mockito.mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    @Test
    void registerOrganization_provisionsAllThreeSchemasIssuesInviteAndActivates() {
        SubscriptionPlanEntity growthPlan = SubscriptionPlanEntity.builder()
                .planCode("GROWTH")
                .displayName("Growth Tier")
                .includedMonthlyCredits(40000L)
                .maxAgentSeats(25)
                .entitlements("OMNICHANNEL_CHAT,RAG_KNOWLEDGE,VOICE_STREAMING")
                .build();
        when(planRepository.findById("GROWTH")).thenReturn(Optional.of(growthPlan));
        when(organizationRepository.existsByTenantKey("abc_ecommerce")).thenReturn(false);

        final OrganizationEntity[] storedOrg = new OrganizationEntity[1];
        when(organizationRepository.save(any(OrganizationEntity.class))).thenAnswer(inv -> {
            OrganizationEntity entity = inv.getArgument(0);
            storedOrg[0] = entity;
            return entity;
        });
        when(organizationRepository.findById(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(storedOrg[0]));

        final SubscriptionEntity[] storedSub = new SubscriptionEntity[1];
        when(subscriptionRepository.save(any(SubscriptionEntity.class))).thenAnswer(inv -> {
            storedSub[0] = inv.getArgument(0);
            return storedSub[0];
        });
        when(subscriptionRepository.findByOrganizationId(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(storedSub[0]));

        final CreditWalletEntity[] storedWallet = new CreditWalletEntity[1];
        when(creditWalletRepository.save(any(CreditWalletEntity.class))).thenAnswer(inv -> {
            storedWallet[0] = inv.getArgument(0);
            return storedWallet[0];
        });
        when(creditWalletRepository.findByOrganizationId(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(storedWallet[0]));
        when(ledgerRepository.save(any(CreditLedgerEntryEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        TenantAdminInvitationEntity inviteEntity = TenantAdminInvitationEntity.builder()
                .id(UUID.randomUUID())
                .email("admin@abc.com")
                .fullName("Riya Sharma")
                .status("PENDING")
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(invitationService.createOrReplaceInvitation(any(), eq("admin@abc.com"), eq("Riya Sharma"), any(), any()))
                .thenReturn(new IssuedInvitation(inviteEntity, "raw-invite-token-abc"));
        when(invitationRepository.findFirstByOrganizationIdOrderByCreatedAtDesc(any()))
                .thenReturn(Optional.of(inviteEntity));

        when(coreMigrationRunner.provisionAndMigrateTenantSchema("tenant_abc_ecommerce")).thenReturn(5);
        when(downstreamGrpcClient.provisionAiTenantSchema(any()))
                .thenReturn(ProvisionTenantSchemaResponse.builder().success(true).build());
        when(downstreamGrpcClient.provisionIntegrationTenantSchema(any()))
                .thenReturn(ProvisionTenantSchemaResponse.builder().success(true).build());

        RegisterOrganizationRequestDto req = RegisterOrganizationRequestDto.builder()
                .organizationName("ABC E-commerce")
                .adminFullName("Riya Sharma")
                .adminEmail("admin@abc.com")
                .industryType("ECOMMERCE")
                .planCode("GROWTH")
                .billingCycle("MONTHLY")
                .maxAgentSeats(35)
                .aiMonthlyLimitCredits(50000L)
                .build();

        OrganizationDetailDto result = service.registerOrganization(platformAdmin, req);

        assertThat(result.getTenantKey()).isEqualTo("abc_ecommerce");
        assertThat(result.getTenantSchema()).isEqualTo("tenant_abc_ecommerce");
        assertThat(result.getStatus()).isEqualTo("ACTIVE");
        assertThat(result.getMaxAgentSeats()).isEqualTo(35);
        assertThat(result.getAiUsageLimitCredits()).isEqualTo(50000L);
        assertThat(result.getInvitationToken()).isEqualTo("raw-invite-token-abc");
        assertThat(result.getInvitationUrl()).isEqualTo("/accept-invite?token=raw-invite-token-abc");

        ArgumentCaptor<OrganizationEntity> orgCaptor = ArgumentCaptor.forClass(OrganizationEntity.class);
        verify(organizationRepository, times(2)).save(orgCaptor.capture());
        assertThat(orgCaptor.getAllValues().get(1).getStatus()).isEqualTo("ACTIVE");
        verify(coreMigrationRunner).provisionAndMigrateTenantSchema("tenant_abc_ecommerce");
        verify(downstreamGrpcClient).provisionAiTenantSchema(any());
        verify(downstreamGrpcClient).provisionIntegrationTenantSchema(any());
    }

    @Test
    void registerOrganization_rollsBackSchemasAndBlocksActivationWhenProvisioningFails() {
        SubscriptionPlanEntity starterPlan = SubscriptionPlanEntity.builder()
                .planCode("STARTER")
                .displayName("Starter Tier")
                .includedMonthlyCredits(10000L)
                .maxAgentSeats(5)
                .entitlements("OMNICHANNEL_CHAT,RAG_KNOWLEDGE")
                .build();
        when(planRepository.findById("STARTER")).thenReturn(Optional.of(starterPlan));
        when(organizationRepository.existsByTenantKey("xyz_hotels")).thenReturn(false);

        final OrganizationEntity[] storedOrg = new OrganizationEntity[1];
        when(organizationRepository.save(any(OrganizationEntity.class))).thenAnswer(inv -> {
            storedOrg[0] = inv.getArgument(0);
            return storedOrg[0];
        });
        when(organizationRepository.findById(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(storedOrg[0]));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(creditWalletRepository.save(any())).thenAnswer(inv -> {
            CreditWalletEntity w = inv.getArgument(0);
            return w;
        });
        when(ledgerRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(coreMigrationRunner.provisionAndMigrateTenantSchema("tenant_xyz_hotels")).thenReturn(5);
        when(downstreamGrpcClient.provisionAiTenantSchema(any()))
                .thenThrow(new RuntimeException("AI Knowledge DB unavailable"));

        RegisterOrganizationRequestDto req = RegisterOrganizationRequestDto.builder()
                .organizationName("XYZ Hotels")
                .adminFullName("Arjun Mehta")
                .adminEmail("admin@xyzhotels.com")
                .industryType("HOSPITALITY")
                .planCode("STARTER")
                .build();

        ApiException ex = assertThrows(ApiException.class, () -> service.registerOrganization(platformAdmin, req));
        assertEquals(HttpStatus.BAD_GATEWAY, ex.getHttpStatus());
        assertThat(storedOrg[0].getStatus()).isEqualTo("PROVISION_FAILED");
        verify(downstreamGrpcClient).rollbackAiTenantSchema(any());
        verify(downstreamGrpcClient).rollbackIntegrationTenantSchema(any());
        verify(coreMigrationRunner).dropTenantSchemaOnRollback("tenant_xyz_hotels");
    }

    @Test
    void lifecycleStatusAndSubscriptionUpdatesEnforceDeactivatedAndLimits() {
        UUID orgId = UUID.randomUUID();
        OrganizationEntity org = OrganizationEntity.builder()
                .id(orgId)
                .tenantKey("abc_ecommerce")
                .tenantSchema("tenant_abc_ecommerce")
                .name("ABC E-commerce")
                .adminEmail("admin@abc.com")
                .industryType("ECOMMERCE")
                .isolationMode("SCHEMA_PER_TENANT")
                .status("ACTIVE")
                .defaultTimezone("Asia/Kolkata")
                .defaultLanguage("en")
                .build();
        SubscriptionEntity sub = SubscriptionEntity.builder()
                .id(UUID.randomUUID())
                .organizationId(orgId)
                .planCode("STARTER")
                .billingCycle("MONTHLY")
                .includedMonthlyCredits(10000L)
                .aiMonthlyLimitCredits(10000L)
                .maxAgentSeats(5)
                .entitlements("OMNICHANNEL_CHAT")
                .status("ACTIVE")
                .currentPeriodStart(Instant.now())
                .currentPeriodEnd(Instant.now().plusSeconds(86400))
                .build();
        CreditWalletEntity wallet = CreditWalletEntity.builder()
                .id(UUID.randomUUID())
                .organizationId(orgId)
                .availableCredits(new BigDecimal("10000.00"))
                .reservedCredits(BigDecimal.ZERO)
                .lifetimeGrantedCredits(new BigDecimal("10000.00"))
                .lifetimeConsumedCredits(BigDecimal.ZERO)
                .autoRechargeEnabled(true)
                .autoRechargeThreshold(new BigDecimal("2000.00"))
                .autoRechargeAmount(new BigDecimal("27500.00"))
                .build();

        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organizationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(subscriptionRepository.findByOrganizationId(orgId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(creditWalletRepository.findByOrganizationId(orgId)).thenReturn(Optional.of(wallet));
        when(creditWalletRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(wallet));
        when(creditWalletRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(planRepository.findById("ENTERPRISE")).thenReturn(Optional.of(SubscriptionPlanEntity.builder()
                .planCode("ENTERPRISE")
                .displayName("Enterprise Tier")
                .includedMonthlyCredits(125000L)
                .maxAgentSeats(100)
                .entitlements("OMNICHANNEL_CHAT,VOICE_STREAMING,ENTERPRISE_BYOK")
                .build()));

        UpdateTenantStatusRequestDto deactivateReq = new UpdateTenantStatusRequestDto("DEACTIVATED", "Contract ended");
        OrganizationDetailDto deactivated = service.updateOrganizationStatus(orgId, deactivateReq);
        assertThat(deactivated.getStatus()).isEqualTo("DEACTIVATED");
        assertThat(deactivated.getDeactivatedAtUtc()).isNotNull();
        verify(refreshTokenRepository).revokeAllForOrganization(eq(orgId), any(Instant.class));

        OrganizationDetailDto reactivated = service.updateOrganizationStatus(
                orgId, new UpdateTenantStatusRequestDto("ACTIVE", null));
        assertThat(reactivated.getStatus()).isEqualTo("ACTIVE");

        OrganizationDetailDto upgraded = service.updateOrganizationSubscription(
                orgId,
                UpdateOrganizationSubscriptionRequestDto.builder()
                        .planCode("ENTERPRISE")
                        .billingCycle("ANNUAL")
                        .maxAgentSeats(120)
                        .aiMonthlyLimitCredits(200000L)
                        .syncWalletToLimit(true)
                        .build());

        assertThat(upgraded.getPlanCode()).isEqualTo("ENTERPRISE");
        assertThat(upgraded.getMaxAgentSeats()).isEqualTo(120);
        assertThat(upgraded.getAiUsageLimitCredits()).isEqualTo(200000L);
        assertThat(upgraded.getAvailableCredits()).isEqualByComparingTo("200000.00");
    }
}
