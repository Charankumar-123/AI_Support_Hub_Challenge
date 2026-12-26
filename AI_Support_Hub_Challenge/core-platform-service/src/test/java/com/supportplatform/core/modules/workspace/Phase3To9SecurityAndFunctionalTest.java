package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AesGcmCryptoService;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.global.security.JwtAuthenticationFilter;
import com.supportplatform.core.global.security.JwtTokenProvider;
import com.supportplatform.core.global.security.AuthCookieService;
import com.supportplatform.core.global.security.TenantUserStatusCache;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.entity.TenantMonthlyUsageEntity;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.billing.repository.TenantMonthlyUsageRepository;
import com.supportplatform.core.modules.billing.service.TenantUsageAndQuotaService;
import com.supportplatform.core.modules.iam.dto.request.TenantLoginRequestDto;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserRepository;
import com.supportplatform.core.modules.iam.repository.RefreshTokenRepository;
import com.supportplatform.core.modules.iam.service.AuthService;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.platformiam.service.PlatformRbacService;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantAdminInvitationRepository;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RouteTicketRequest;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.InviteAgentRequestDto;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.AgentAvailabilityRepository;
import com.supportplatform.core.modules.workspace.repository.AgentPresenceRepository;
import com.supportplatform.core.modules.workspace.repository.AgentProfileRepository;
import com.supportplatform.core.modules.workspace.repository.AgentSkillRepository;
import com.supportplatform.core.modules.workspace.repository.AgentTransferHistoryRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.SupportTeamRepository;
import com.supportplatform.core.modules.workspace.repository.TeamMemberRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRoleRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketAssignmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.repository.UserDepartmentAssignmentRepository;
import com.supportplatform.core.modules.workspace.service.AgentProfileAndPresenceService;
import com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService;
import com.supportplatform.core.modules.workspace.service.TenantAgentService;
import com.supportplatform.core.modules.workspace.service.TenantRbacService;
import com.supportplatform.core.modules.workspace.service.TicketAuditService;
import com.supportplatform.core.modules.workspace.service.TicketHistoryService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Phase3To9SecurityAndFunctionalTest {

    @Test
    void tenantAdminAgentInviteEnforcesSeatLimitAndSoftDeactivateRevokesTokens() {
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        TenantRoleRepository roleRepo = mock(TenantRoleRepository.class);
        SubscriptionRepository subRepo = mock(SubscriptionRepository.class);
        OrganizationRepository orgRepo = mock(OrganizationRepository.class);
        SupportTeamRepository teamRepo = mock(SupportTeamRepository.class);
        TeamMemberRepository memberRepo = mock(TeamMemberRepository.class);
        UserDepartmentAssignmentRepository deptAssignRepo = mock(UserDepartmentAssignmentRepository.class);
        AgentProfileRepository profileRepo = mock(AgentProfileRepository.class);
        AgentAvailabilityRepository availRepo = mock(AgentAvailabilityRepository.class);
        AgentWorkloadRepository workloadRepo = mock(AgentWorkloadRepository.class);
        AgentPresenceRepository presenceRepo = mock(AgentPresenceRepository.class);
        AgentSkillRepository skillRepo = mock(AgentSkillRepository.class);
        AgentProfileAndPresenceService presenceService = mock(AgentProfileAndPresenceService.class);
        TenantAdminInvitationService inviteService = mock(TenantAdminInvitationService.class);
        TenantAdminInvitationRepository inviteRepo = mock(TenantAdminInvitationRepository.class);
        RefreshTokenService refreshService = mock(RefreshTokenService.class);
        TenantUserStatusCache statusCache = mock(TenantUserStatusCache.class);
        TenantAuditLogRepository auditRepo = mock(TenantAuditLogRepository.class);

        TenantAgentService service = new TenantAgentService(
                userRepo, roleRepo, subRepo, orgRepo, teamRepo, memberRepo, deptAssignRepo,
                profileRepo, availRepo, workloadRepo, presenceRepo, skillRepo,
                presenceService, inviteService, inviteRepo, refreshService, statusCache,
                auditRepo, new BCryptPasswordEncoder());

        UUID orgId = UUID.randomUUID();
        OrganizationEntity org = OrganizationEntity.builder()
                .id(orgId).tenantKey("abc_ecommerce").tenantSchema("tenant_abc_ecommerce").name("ABC").status("ACTIVE").build();
        SubscriptionEntity sub = SubscriptionEntity.builder()
                .id(UUID.randomUUID()).organizationId(orgId).planCode("STARTER").maxAgentSeats(20).build();
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));
        when(subRepo.findByOrganizationId(orgId)).thenReturn(Optional.of(sub));
        when(userRepo.countByStatusIn(List.of("ACTIVE", "PENDING_INVITE"))).thenReturn(20L);

        AuthenticatedUserPrincipal admin = AuthenticatedUserPrincipal.builder()
                .userId(UUID.randomUUID()).userScope("TENANT").organizationId(orgId)
                .tenantKey("abc_ecommerce").tenantSchema("tenant_abc_ecommerce")
                .roles(List.of("ORG_ADMIN")).build();

        ApiException seatEx = assertThrows(ApiException.class, () -> service.inviteAgent(
                admin,
                InviteAgentRequestDto.builder()
                        .fullName("Agent 21").email("agent21@abc.com").roleCode("SUPPORT_AGENT").build()));
        assertEquals(HttpStatus.CONFLICT, seatEx.getHttpStatus());

        // Soft deactivate preserves entity & revokes tokens
        UUID agentId = UUID.randomUUID();
        TenantUserEntity existingAgent = TenantUserEntity.builder()
                .id(agentId).email("rahul@abc.com").fullName("Rahul").roleCode("SUPPORT_AGENT").status("ACTIVE").build();
        when(userRepo.findById(agentId)).thenReturn(Optional.of(existingAgent));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var detail = service.softDeactivateAgent(admin, agentId);
        assertThat(detail.getStatus()).isEqualTo("DEACTIVATED");
        verify(userRepo, never()).delete(any());
        verify(refreshService).revokeAllSessionsForUser(agentId, "TENANT");
        verify(statusCache).evictUser(orgId, agentId);
    }

    @Test
    void concurrentTicketClaimFailsSafelyOnSecondWorker() {
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketAssignmentRepository assignRepo = mock(TicketAssignmentRepository.class);
        AgentWorkloadRepository workloadRepo = mock(AgentWorkloadRepository.class);
        AgentTransferHistoryRepository transferRepo = mock(AgentTransferHistoryRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        AgentProfileAndPresenceService agentService = mock(AgentProfileAndPresenceService.class);
        TicketHistoryService historyService = mock(TicketHistoryService.class);
        TicketAuditService auditService = mock(TicketAuditService.class);

        AgentRoutingEngineService engine = new AgentRoutingEngineService(
                ticketRepo, assignRepo, workloadRepo, transferRepo, userRepo,
                agentService, historyService, auditService);

        UUID ticketId = UUID.randomUUID();
        UUID sup2Id = UUID.randomUUID();
        when(ticketRepo.findById(ticketId)).thenReturn(Optional.of(TicketEntity.builder()
                .id(ticketId).ticketNumber("TKT-9001").status("OPEN").priority("HIGH").version(1L).build()));
        when(agentService.getAgentRosterItem(sup2Id)).thenReturn(AgentRosterItemDto.builder()
                .userId(sup2Id).fullName("Supervisor Two").maxConcurrentTickets(10).build());
        when(workloadRepo.incrementTicketLoadIfUnderLimit(eq(sup2Id), anyInt(), any())).thenReturn(1);
        // Simulate another supervisor already won the atomic claim CAS update
        when(ticketRepo.claimUnassignedTicket(eq(ticketId), eq(sup2Id), any(), any(), eq("CLAIM"), any())).thenReturn(0);

        AuthenticatedUserPrincipal sup2 = AuthenticatedUserPrincipal.builder()
                .userId(sup2Id).userScope("TENANT").roles(List.of("SUPERVISOR")).build();

        ApiException ex = assertThrows(ApiException.class, () -> engine.claimUnassignedTicket(ticketId, sup2));
        assertEquals(HttpStatus.CONFLICT, ex.getHttpStatus());
        verify(workloadRepo).decrementTicketLoad(eq(sup2Id), any());
    }

    @Test
    void aesGcmEncryptsAndMasksChannelCredentialsAtRest() {
        AesGcmCryptoService crypto = new AesGcmCryptoService("unit-test-encryption-key-secret-2026");
        String raw = "EAAGm0PX4ZCpsBA-secret-whatsapp-token-9876";
        String encrypted = crypto.encrypt(raw);

        assertThat(encrypted).startsWith("enc:v1:");
        assertThat(encrypted).doesNotContain(raw);
        assertThat(crypto.decrypt(encrypted)).isEqualTo(raw);
        assertThat(AesGcmCryptoService.maskSecret(raw)).isEqualTo("••••••••9876");
    }

    @Test
    void saasQuotaEnforcesConversationAndStorageLimits() {
        TenantMonthlyUsageRepository usageRepo = mock(TenantMonthlyUsageRepository.class);
        SubscriptionRepository subRepo = mock(SubscriptionRepository.class);
        TenantUsageAndQuotaService quotaService = new TenantUsageAndQuotaService(usageRepo, subRepo);

        UUID orgId = UUID.randomUUID();
        when(subRepo.findByOrganizationId(orgId)).thenReturn(Optional.of(SubscriptionEntity.builder()
                .organizationId(orgId).monthlyConversationLimit(100L).storageLimitMb(1L).build()));
        when(usageRepo.findForUpdate(eq(orgId), any())).thenReturn(Optional.of(TenantMonthlyUsageEntity.builder()
                .organizationId(orgId).conversationsCount(100L).storageBytesUsed(900_000L).build()));

        ApiException convEx = assertThrows(ApiException.class, () -> quotaService.recordConversationStarted(orgId));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, convEx.getHttpStatus());

        ApiException storageEx = assertThrows(ApiException.class, () -> quotaService.checkAndRecordStorageBytes(orgId, 500_000L));
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, storageEx.getHttpStatus());
    }

    @Test
    void deactivatedAgentTokenRejectedImmediatelyByJwtFilterAndAccountLocksAfterFiveFailures() throws Exception {
        JwtTokenProvider jwtProvider = new JwtTokenProvider(
                "unit-test-enterprise-zero-trust-signing-key-2026-256bit", 15L);
        AuthCookieService cookieService = new AuthCookieService();
        TenantUserStatusCache statusCache = mock(TenantUserStatusCache.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtProvider, cookieService);
        ReflectionTestUtils.setField(filter, "userStatusCache", statusCache);

        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String jwt = jwtProvider.generateAccessToken(AuthenticatedUserPrincipal.builder()
                .userId(userId).userScope("TENANT").organizationId(orgId)
                .tenantKey("abc_ecommerce").tenantSchema("tenant_abc_ecommerce")
                .email("deactivated@abc.com").fullName("Deactivated Agent")
                .roles(List.of("SUPPORT_AGENT")).functionalities(List.of("TICKET_QUEUE_VIEW")).build());

        when(statusCache.isTenantSessionActive(orgId, "tenant_abc_ecommerce", userId)).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/workspace/tickets");
        req.addHeader("Authorization", "Bearer " + jwt);
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);
        assertEquals(401, res.getStatus());
        verify(chain, never()).doFilter(any(), any());

        // Account lockout after 5 failed attempts
        PlatformUserRepository platformUserRepo = mock(PlatformUserRepository.class);
        TenantUserRepository tenantUserRepo = mock(TenantUserRepository.class);
        OrganizationRepository orgRepo = mock(OrganizationRepository.class);
        SubscriptionRepository subRepo = mock(SubscriptionRepository.class);
        PlatformRbacService platformRbac = mock(PlatformRbacService.class);
        TenantRbacService tenantRbac = mock(TenantRbacService.class);
        RefreshTokenService refreshService = mock(RefreshTokenService.class);
        AuthService authService = new AuthService(
                orgRepo, subRepo, platformUserRepo, platformRbac,
                tenantUserRepo, tenantRbac, refreshService, new BCryptPasswordEncoder(), jwtProvider);

        when(orgRepo.findByTenantKey("abc_ecommerce")).thenReturn(Optional.of(OrganizationEntity.builder()
                .id(orgId).tenantKey("abc_ecommerce").tenantSchema("tenant_abc_ecommerce").status("ACTIVE").build()));
        TenantUserEntity agent = TenantUserEntity.builder()
                .id(userId).email("rahul@abc.com").passwordHash(new BCryptPasswordEncoder().encode("Correct#2026"))
                .roleCode("SUPPORT_AGENT").status("ACTIVE").failedLoginAttempts(4).build();
        when(tenantUserRepo.findByEmailIgnoreCase("rahul@abc.com")).thenReturn(Optional.of(agent));
        when(tenantUserRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // 5th wrong attempt triggers lock
        assertThrows(ApiException.class, () -> authService.tenantLogin(
                new TenantLoginRequestDto("abc_ecommerce", "rahul@abc.com", "WrongPass")));
        assertThat(agent.getLockedUntil()).isAfter(Instant.now());

        // 6th attempt returns 423 LOCKED even with correct password
        ApiException lockedEx = assertThrows(ApiException.class, () -> authService.tenantLogin(
                new TenantLoginRequestDto("abc_ecommerce", "rahul@abc.com", "Correct#2026")));
        assertEquals(HttpStatus.LOCKED, lockedEx.getHttpStatus());
    }
}
