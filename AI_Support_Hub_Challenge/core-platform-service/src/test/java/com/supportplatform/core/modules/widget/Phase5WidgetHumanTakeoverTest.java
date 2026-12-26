package com.supportplatform.core.modules.widget;

import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.widget.dto.SupportWidgetCustomerContext;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.RequestHumanHandoffRequest;
import com.supportplatform.core.modules.widget.repository.ConversationAttachmentRepository;
import com.supportplatform.core.modules.widget.service.SupportWidgetAiService;
import com.supportplatform.core.modules.widget.service.SupportWidgetAttachmentService;
import com.supportplatform.core.modules.widget.service.SupportWidgetConversationService;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.ConversationOwnershipDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationOwnershipEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.AgentTransferHistoryRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationOwnershipRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketAttachmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.AgentProfileAndPresenceService;
import com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import com.supportplatform.core.modules.workspace.service.TicketAuditService;
import com.supportplatform.core.modules.workspace.service.TicketHistoryService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import com.supportplatform.core.modules.workspace.service.VoiceHandoffBridgeClient;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Phase5WidgetHumanTakeoverTest {

    @Test
    void customerWidgetRequestsHumanCreatesTicketAndBroadcastsStompEvents() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        ConversationAttachmentRepository attRepo = mock(ConversationAttachmentRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketAttachmentRepository ticketAttRepo = mock(TicketAttachmentRepository.class);
        TicketManagementService ticketSvc = mock(TicketManagementService.class);
        ConversationOwnershipService ownershipSvc = mock(ConversationOwnershipService.class);
        SupportWidgetAttachmentService attSvc = mock(SupportWidgetAttachmentService.class);
        SupportWidgetAiService aiSvc = mock(SupportWidgetAiService.class);
        SimpMessagingTemplate wsTemplate = mock(SimpMessagingTemplate.class);

        SupportWidgetConversationService svc = new SupportWidgetConversationService(
                convRepo, msgRepo, attRepo, ticketRepo, ticketAttRepo,
                ticketSvc, ownershipSvc, attSvc, aiSvc, wsTemplate);

        UUID customerId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        OrganizationEntity org = OrganizationEntity.builder()
                .id(UUID.randomUUID())
                .tenantKey("ecommerce_tenant")
                .tenantSchema("tenant_ecommerce_tenant")
                .name("ModernStore")
                .status("ACTIVE")
                .build();
        SupportWidgetCustomerContext ctx = new SupportWidgetCustomerContext(
                org, "ecommerce-tenant", customerId, "42", "Charan", "charan@example.com", "CUSTOMER");

        ConversationEntity conv = ConversationEntity.builder()
                .id(convId)
                .customerId(customerId)
                .channelType("WEB_TEXT_CHAT")
                .status("OPEN")
                .ownershipState("AI_ACTIVE")
                .title("Delayed delivery #1024")
                .build();

        when(convRepo.findByIdAndCustomerId(convId, customerId)).thenReturn(Optional.of(conv));
        when(ticketRepo.findByConversationIdInOrderByCreatedAtDesc(List.of(convId))).thenReturn(List.of());
        TicketEntity createdTicket = TicketEntity.builder()
                .id(UUID.randomUUID())
                .ticketNumber("TKT-9100")
                .customerId(customerId)
                .conversationId(convId)
                .categoryCode("GENERAL")
                .priority("HIGH")
                .status("OPEN")
                .subject("Delayed delivery #1024")
                .build();
        when(ticketSvc.createInteractionTicket(
                eq(customerId), eq(convId), eq("WEB_TEXT_CHAT"), eq("HIGH"), eq("OPEN"),
                eq("Delayed delivery #1024"), eq("GENERAL"))).thenReturn(createdTicket);
        when(ticketRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(attRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of());
        when(msgRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of());
        when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(ownershipSvc.requestHumanHandoff(eq(convId), any(), any(), eq("GENERAL"), eq("HIGH"), eq(null)))
                .thenReturn(ConversationOwnershipDto.builder()
                        .conversationId(convId)
                        .ownershipState("HUMAN_REQUESTED")
                        .estimatedWaitMinutes(1)
                        .build());

        var res = svc.requestHumanHandoff(ctx, convId, new RequestHumanHandoffRequest("Need agent for delivery"));
        assertThat(res.getOwnershipState()).isEqualTo("HUMAN_REQUESTED");
        assertThat(res.getTicket().getTicketNumber()).isEqualTo("TKT-9100");
        assertThat(res.getSystemMessage().getSenderType()).isEqualTo("SYSTEM");
        verify(wsTemplate, atLeastOnce()).convertAndSend(eq("/topic/support/conversations/" + convId), any(Map.class));
    }

    @Test
    void supportsSupervisorAssignmentFromQueueAndAgentCompleteTransition() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationOwnershipRepository ownerRepo = mock(ConversationOwnershipRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        AgentTransferHistoryRepository transferRepo = mock(AgentTransferHistoryRepository.class);
        AgentWorkloadRepository workloadRepo = mock(AgentWorkloadRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        CustomerRepository custRepo = mock(CustomerRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        AgentProfileAndPresenceService agentService = mock(AgentProfileAndPresenceService.class);
        AgentRoutingEngineService routingEngine = mock(AgentRoutingEngineService.class);
        TicketHistoryService historyService = mock(TicketHistoryService.class);
        TicketAuditService auditService = mock(TicketAuditService.class);
        VoiceHandoffBridgeClient voiceBridge = mock(VoiceHandoffBridgeClient.class);
        SimpMessagingTemplate wsTemplate = mock(SimpMessagingTemplate.class);

        ConversationOwnershipService service = new ConversationOwnershipService(
                convRepo, ownerRepo, msgRepo, transferRepo, workloadRepo,
                ticketRepo, custRepo, userRepo, agentService, routingEngine,
                historyService, auditService, voiceBridge);
        ReflectionTestUtils.setField(service, "stompMessagingTemplate", wsTemplate);

        UUID convId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        UUID supId = UUID.randomUUID();

        ConversationEntity conv = ConversationEntity.builder()
                .id(convId)
                .customerId(UUID.randomUUID())
                .channelType("WEB_TEXT_CHAT")
                .status("ESCALATED")
                .ownershipState("HUMAN_REQUESTED")
                .build();
        ConversationOwnershipEntity requested = ConversationOwnershipEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(convId)
                .ownershipState("HUMAN_REQUESTED")
                .version(2L)
                .build();
        ConversationOwnershipEntity active = ConversationOwnershipEntity.builder()
                .id(requested.getId())
                .conversationId(convId)
                .ownershipState("HUMAN_ACTIVE")
                .activeAgentId(agentId)
                .version(3L)
                .build();
        ConversationOwnershipEntity completed = ConversationOwnershipEntity.builder()
                .id(requested.getId())
                .conversationId(convId)
                .ownershipState("COMPLETED")
                .previousAgentId(agentId)
                .version(4L)
                .build();

        AuthenticatedUserPrincipal supervisor = AuthenticatedUserPrincipal.builder()
                .userId(supId).fullName("Alex Supervisor").email("sup@brand.com")
                .roles(List.of("SUPERVISOR")).functionalities(List.of()).entitlements(List.of()).build();
        AuthenticatedUserPrincipal agent = AuthenticatedUserPrincipal.builder()
                .userId(agentId).fullName("Priya Specialist").email("priya@brand.com")
                .roles(List.of("SUPPORT_AGENT")).functionalities(List.of()).entitlements(List.of()).build();

        when(convRepo.findById(convId)).thenReturn(Optional.of(conv));
        when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(msgRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of());
        when(agentService.getAgentRosterItem(agentId)).thenReturn(AgentRosterItemDto.builder()
                .userId(agentId).fullName("Priya Specialist").email("priya@brand.com")
                .maxConcurrentConversations(3).build());
        when(workloadRepo.incrementConversationLoadIfUnderLimit(eq(agentId), eq(3), any())).thenReturn(1);

        // 1. Supervisor directly assigns queued HUMAN_REQUESTED conversation -> HUMAN_ACTIVE
        when(ownerRepo.findByConversationId(convId)).thenReturn(Optional.of(requested), Optional.of(active));
        when(ownerRepo.atomicTakeOver(eq(convId), eq(2L), eq(agentId), any(Long.class), any(), any())).thenReturn(1);
        var assigned = service.transferConversation(convId, agentId, "Supervisor assignment", supervisor);
        assertThat(assigned.getOwnershipState()).isEqualTo("HUMAN_ACTIVE");

        // 2. Agent marks conversation COMPLETED -> decrements workload, resolves linked ticket, broadcasts OWNERSHIP
        TicketEntity linkedTicket = TicketEntity.builder()
                .id(UUID.randomUUID()).ticketNumber("TKT-9101").conversationId(convId).status("IN_PROGRESS").build();
        when(ticketRepo.findFirstByConversationIdOrderByCreatedAtDesc(convId)).thenReturn(Optional.of(linkedTicket));
        when(ownerRepo.findByConversationId(convId)).thenReturn(Optional.of(active), Optional.of(completed));
        when(ownerRepo.atomicComplete(eq(convId), eq(3L), any())).thenReturn(1);

        var done = service.completeByAgent(convId, "Solved issue", agent);
        assertThat(done.getOwnershipState()).isEqualTo("COMPLETED");
        assertThat(linkedTicket.getStatus()).isEqualTo("RESOLVED");
        verify(workloadRepo).decrementConversationLoad(eq(agentId), any());
        verify(wsTemplate, atLeastOnce()).convertAndSend(
                eq("/topic/support/conversations/" + convId),
                (Object) argThat(ev -> ev instanceof Map<?, ?> m && "OWNERSHIP".equals(m.get("type"))));
    }
}
