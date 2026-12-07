package com.supportplatform.core.modules.workspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserRepository;
import com.supportplatform.core.modules.platformops.service.PlatformOpsService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OnboardingRegistrationRepository;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import com.supportplatform.core.modules.tenant.saga.TenantProvisioningSagaOrchestrator;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationWorkspaceService;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Sprint2ScalabilityRegressionTest {

    @Test
    void listConversationsUsesConstantBatchQueriesInsteadOfNPlusOne() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        ConversationToolCallRepository toolRepo = mock(ConversationToolCallRepository.class);
        CustomerRepository custRepo = mock(CustomerRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        AiOrchestratorHttpClient aiClient = mock(AiOrchestratorHttpClient.class);

        UUID c1 = UUID.randomUUID();
        UUID c2 = UUID.randomUUID();
        UUID cust1 = UUID.randomUUID();
        UUID cust2 = UUID.randomUUID();

        List<ConversationEntity> convs = List.of(
                ConversationEntity.builder().id(c1).customerId(cust1).channelType("WEB_TEXT_CHAT")
                        .status("OPEN").aiHandled(true).createdAt(Instant.now()).updatedAt(Instant.now()).build(),
                ConversationEntity.builder().id(c2).customerId(cust2).channelType("WEB_VOICE_CHAT")
                        .status("OPEN").aiHandled(true).createdAt(Instant.now()).updatedAt(Instant.now()).build()
        );

        when(convRepo.findAllByOrderByUpdatedAtDesc(any(Pageable.class))).thenReturn(new PageImpl<>(convs));
        when(custRepo.findAllById(anyCollection())).thenReturn(List.of(
                CustomerEntity.builder().id(cust1).fullName("Alice").build(),
                CustomerEntity.builder().id(cust2).fullName("Bob").build()
        ));
        when(msgRepo.countByConversationIdIn(anyCollection())).thenReturn(List.<Object[]>of(
                new Object[]{c1, 4L}, new Object[]{c2, 7L}
        ));
        when(toolRepo.countByConversationIdIn(anyCollection())).thenReturn(List.<Object[]>of(
                new Object[]{c1, 1L}
        ));
        when(ticketRepo.findByConversationIdInOrderByCreatedAtDesc(anyCollection())).thenReturn(List.of());

        ConversationWorkspaceService svc = new ConversationWorkspaceService(
                convRepo, msgRepo, toolRepo, custRepo, ticketRepo, aiClient);
        var page = svc.listConversations("ALL", "ALL", 0, 20);

        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getContent().get(0).getMessageCount()).isEqualTo(4);
        assertThat(page.getContent().get(1).getMessageCount()).isEqualTo(7);

        // Verify constant batch queries and ZERO per-row N+1 queries
        verify(custRepo, times(1)).findAllById(anyCollection());
        verify(msgRepo, times(1)).countByConversationIdIn(anyCollection());
        verify(toolRepo, times(1)).countByConversationIdIn(anyCollection());
        verify(ticketRepo, times(1)).findByConversationIdInOrderByCreatedAtDesc(anyCollection());
        verify(custRepo, never()).findById(any());
        verify(msgRepo, never()).findByConversationIdOrderByCreatedAtAsc(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void platformOpsOverviewAndListTenantsAvoidFindAllAndNPlusOne() {
        OrganizationRepository orgRepo = mock(OrganizationRepository.class);
        OnboardingRegistrationRepository regRepo = mock(OnboardingRegistrationRepository.class);
        TenantProvisioningSagaLogRepository sagaRepo = mock(TenantProvisioningSagaLogRepository.class);
        SubscriptionRepository subRepo = mock(SubscriptionRepository.class);
        CreditWalletRepository walletRepo = mock(CreditWalletRepository.class);
        PlatformUserRepository userRepo = mock(PlatformUserRepository.class);
        TenantProvisioningSagaOrchestrator sagaOrch = mock(TenantProvisioningSagaOrchestrator.class);
        ObjectProvider<DiscoveryClient> discoveryProvider = mock(ObjectProvider.class);

        when(orgRepo.count()).thenReturn(12L);
        when(orgRepo.countByStatusIgnoreCase("ACTIVE")).thenReturn(10L);
        when(orgRepo.countByStatusIgnoreCase("SUSPENDED")).thenReturn(2L);
        when(sagaRepo.countBySagaStatusNotIgnoreCase("COMPLETED")).thenReturn(1L);
        when(regRepo.count()).thenReturn(15L);
        when(userRepo.count()).thenReturn(3L);

        PlatformOpsService ops = new PlatformOpsService(
                orgRepo, regRepo, sagaRepo, subRepo, walletRepo, userRepo, sagaOrch, discoveryProvider);

        var overview = ops.getPlatformOverview();
        assertThat(overview.getTotalTenants()).isEqualTo(12L);
        assertThat(overview.getActiveTenants()).isEqualTo(10L);
        assertThat(overview.getPendingOrFailedSagas()).isEqualTo(1L);
        verify(orgRepo, never()).findAll();
        verify(sagaRepo, never()).findAll();

        UUID org1 = UUID.randomUUID();
        UUID org2 = UUID.randomUUID();
        when(orgRepo.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                OrganizationEntity.builder().id(org1).name("Org 1").tenantKey("org1").status("ACTIVE").build(),
                OrganizationEntity.builder().id(org2).name("Org 2").tenantKey("org2").status("ACTIVE").build()
        )));
        when(subRepo.findByOrganizationIdIn(anyCollection())).thenReturn(List.of(
                SubscriptionEntity.builder().organizationId(org1).planCode("PRO").billingCycle("MONTHLY").build()
        ));
        when(walletRepo.findByOrganizationIdIn(anyCollection())).thenReturn(List.of(
                CreditWalletEntity.builder().organizationId(org1).availableCredits(new BigDecimal("100.00")).build()
        ));

        var tenants = ops.listTenants(0, 20);
        assertThat(tenants.getContent()).hasSize(2);
        verify(subRepo, times(1)).findByOrganizationIdIn(anyCollection());
        verify(walletRepo, times(1)).findByOrganizationIdIn(anyCollection());
        verify(subRepo, never()).findByOrganizationId(any());
        verify(walletRepo, never()).findByOrganizationId(any());
    }

    @Test
    void aiOrchestratorClientOpensCircuitBreakerAfterConsecutiveFailures() {
        // Point to an unreachable loopback port so calls fail cleanly
        AiOrchestratorHttpClient client = new AiOrchestratorHttpClient(
                new ObjectMapper(), "http://127.0.0.1:1", "secret");

        for (int i = 0; i < 5; i++) {
            var res = client.orchestrateTurn("tenant_demo", UUID.randomUUID(), "Hi", "User", "WEB_TEXT_CHAT", false, List.of());
            assertThat(res).isEmpty();
        }
        assertThat(client.getCircuitBreakerState()).isEqualTo(CircuitBreaker.State.OPEN);
    }
}
