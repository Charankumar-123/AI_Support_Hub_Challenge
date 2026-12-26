package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationOwnershipEntity;
import com.supportplatform.core.modules.workspace.repository.AgentTransferHistoryRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationOwnershipRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.AgentProfileAndPresenceService;
import com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import com.supportplatform.core.modules.workspace.service.TicketAuditService;
import com.supportplatform.core.modules.workspace.service.TicketHistoryService;
import com.supportplatform.core.modules.workspace.service.VoiceHandoffBridgeClient;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConversationOwnershipStateMachineTest {

    @Test
    void enforcesStateMachineAiSuppressionLiveTakeoverAndReleaseToAi() {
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

        UUID convId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        ConversationEntity conv = ConversationEntity.builder()
                .id(convId)
                .customerId(UUID.randomUUID())
                .channelType("WEB_VOICE_CHAT")
                .status("ACTIVE")
                .aiHandled(true)
                .ownershipState("AI_ACTIVE")
                .build();

        ConversationOwnershipEntity aiOwnership = ConversationOwnershipEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(convId)
                .ownershipState("AI_ACTIVE")
                .stateSequence(1L)
                .version(1L)
                .build();

        ConversationOwnershipEntity requestedOwnership = ConversationOwnershipEntity.builder()
                .id(aiOwnership.getId())
                .conversationId(convId)
                .ownershipState("HUMAN_REQUESTED")
                .queuedAt(Instant.now().minusSeconds(10))
                .stateSequence(2L)
                .version(2L)
                .build();

        ConversationOwnershipEntity humanActiveOwnership = ConversationOwnershipEntity.builder()
                .id(aiOwnership.getId())
                .conversationId(convId)
                .ownershipState("HUMAN_ACTIVE")
                .activeAgentId(agentId)
                .stateSequence(3L)
                .version(3L)
                .build();

        ConversationOwnershipEntity releasedOwnership = ConversationOwnershipEntity.builder()
                .id(aiOwnership.getId())
                .conversationId(convId)
                .ownershipState("AI_ACTIVE")
                .previousAgentId(agentId)
                .stateSequence(4L)
                .version(4L)
                .build();

        when(convRepo.findById(convId)).thenReturn(Optional.of(conv));
        when(msgRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of(
                ConversationMessageEntity.builder()
                        .id(UUID.randomUUID())
                        .conversationId(convId)
                        .senderType("CUSTOMER")
                        .content("I want to speak with a human agent.")
                        .build()
        ));
        when(msgRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(ticketRepo.findFirstByConversationIdOrderByCreatedAtDesc(convId)).thenReturn(Optional.empty());
        when(agentService.listAgentRoster()).thenReturn(List.of());
        when(routingEngine.estimateWaitMinutes(any(), anyLong())).thenReturn(6);

        AuthenticatedUserPrincipal agentPrincipal = AuthenticatedUserPrincipal.builder()
                .userId(agentId)
                .fullName("Priya Specialist")
                .email("priya@brand.com")
                .roles(List.of("SUPPORT_AGENT"))
                .functionalities(List.of())
                .entitlements(List.of())
                .build();

        AgentRosterItemDto rosterAgent = AgentRosterItemDto.builder()
                .userId(agentId)
                .fullName("Priya Specialist")
                .email("priya@brand.com")
                .maxConcurrentConversations(3)
                .build();
        when(agentService.getAgentRosterItem(agentId)).thenReturn(rosterAgent);
        when(workloadRepo.incrementConversationLoadIfUnderLimit(eq(agentId), eq(3), any())).thenReturn(1);

        ConversationOwnershipService service = new ConversationOwnershipService(
                convRepo, ownerRepo, msgRepo, transferRepo, workloadRepo,
                ticketRepo, custRepo, userRepo, agentService, routingEngine,
                historyService, auditService, voiceBridge);

        // Step 1: Initially AI_ACTIVE -> AI allowed
        when(ownerRepo.findByConversationId(convId)).thenReturn(Optional.of(aiOwnership));
        assertThat(service.isAiResponseAllowed(convId)).isTrue();

        // Step 2: Request Human -> HUMAN_REQUESTED -> AI suppressed + wait estimate returned
        when(ownerRepo.atomicRequestHuman(eq(convId), eq(1L), any(), any(), any())).thenReturn(1);
        when(ownerRepo.findByConversationId(convId)).thenReturn(Optional.of(aiOwnership), Optional.of(requestedOwnership));
        var reqRes = service.requestHumanHandoff(convId, "Customer requested human", null, "GENERAL", "HIGH", null);
        assertThat(reqRes.getOwnershipState()).isEqualTo("HUMAN_REQUESTED");
        assertThat(reqRes.getEstimatedWaitMinutes()).isEqualTo(6);

        when(ownerRepo.findByConversationId(convId)).thenReturn(Optional.of(requestedOwnership));
        assertThat(service.isAiResponseAllowed(convId)).isFalse();

        // Cannot send agent reply while still HUMAN_REQUESTED (must accept takeover first)
        assertThatThrownBy(() -> service.sendAgentReply(convId, agentPrincipal, "Hello!", true))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getHttpStatus()).isEqualTo(HttpStatus.CONFLICT));

        // Step 3: Agent accepts takeover -> HUMAN_ACTIVE + VoiceHandoffBridge notified
        when(ownerRepo.atomicTakeOver(eq(convId), eq(2L), eq(agentId), anyLong(), any(), any())).thenReturn(1);
        when(ownerRepo.findByConversationId(convId))
                .thenReturn(Optional.of(requestedOwnership), Optional.of(humanActiveOwnership));
        var acceptRes = service.acceptTakeover(convId, agentPrincipal, "Accepting live voice call");
        assertThat(acceptRes.getOwnershipState()).isEqualTo("HUMAN_ACTIVE");
        verify(voiceBridge).notifyOwnershipChange(eq(convId), eq("HUMAN_ACTIVE"), eq("Priya Specialist"), any());

        // Step 4: Agent replies during HUMAN_ACTIVE -> speaks via VoiceHandoffBridge
        when(ownerRepo.findByConversationId(convId)).thenReturn(Optional.of(humanActiveOwnership));
        assertThat(service.isAiResponseAllowed(convId)).isFalse();
        var msgRes = service.sendAgentReply(convId, agentPrincipal, "Hi, Priya here to resolve this.", true);
        assertThat(msgRes.getSenderType()).isEqualTo("AGENT");
        verify(voiceBridge).sendAgentSpokenReply(
                eq(convId), eq("Priya Specialist"), eq("Hi, Priya here to resolve this."), eq(true));

        // Step 5: Release back to AI -> AI_ACTIVE
        when(ownerRepo.atomicReleaseToAi(eq(convId), eq(3L), any())).thenReturn(1);
        when(ownerRepo.findByConversationId(convId))
                .thenReturn(Optional.of(humanActiveOwnership), Optional.of(releasedOwnership));
        var releaseRes = service.releaseBackToAi(convId, "Customer satisfied", agentPrincipal);
        assertThat(releaseRes.getOwnershipState()).isEqualTo("AI_ACTIVE");
        verify(workloadRepo).decrementConversationLoad(eq(agentId), any());
    }
}
