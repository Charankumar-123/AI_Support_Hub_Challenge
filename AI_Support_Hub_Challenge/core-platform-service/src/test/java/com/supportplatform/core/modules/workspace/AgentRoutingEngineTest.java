package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentSkillDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RouteTicketRequest;
import com.supportplatform.core.modules.workspace.entity.TicketAssignmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.AgentTransferHistoryRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketAssignmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.AgentProfileAndPresenceService;
import com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService;
import com.supportplatform.core.modules.workspace.service.TicketAuditService;
import com.supportplatform.core.modules.workspace.service.TicketHistoryService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentRoutingEngineTest {

    private AgentRosterItemDto buildAgent(
            UUID id, String name, String role, String status, int activeTickets,
            int maxTickets, long rrSeq, String skill, boolean primary) {
        return AgentRosterItemDto.builder()
                .userId(id)
                .fullName(name)
                .email(name.toLowerCase().replace(" ", "") + "@brand.com")
                .roleCode(role)
                .availabilityStatus(status)
                .online(!"OFFLINE".equals(status))
                .withinShift(true)
                .autoAcceptEnabled(true)
                .activeTicketCount(activeTickets)
                .maxConcurrentTickets(maxTickets)
                .activeConversationCount(0)
                .maxConcurrentConversations(3)
                .routingWeight(100)
                .roundRobinSeq(rrSeq)
                .eligibleForAutoRoute("AVAILABLE".equals(status) && activeTickets < maxTickets)
                .skills(List.of(new AgentSkillDto(skill, 5, primary)))
                .build();
    }

    @Test
    void combinesSkillBasedAndLeastLoadedRoutingCleanly() {
        UUID agentA = UUID.randomUUID();
        UUID agentB = UUID.randomUUID();
        UUID agentC = UUID.randomUUID();

        List<AgentRosterItemDto> roster = List.of(
                buildAgent(agentA, "Agent A", "SUPPORT_AGENT", "AVAILABLE", 8, 10, 8L, "TECHNICAL", true),
                buildAgent(agentB, "Agent B", "SUPPORT_AGENT", "AVAILABLE", 3, 10, 3L, "TECHNICAL", true),
                buildAgent(agentC, "Agent C", "SUPPORT_AGENT", "AVAILABLE", 1, 10, 1L, "BILLING", true)
        );

        AgentRoutingEngineService engine = new AgentRoutingEngineService(
                mock(TicketRepository.class),
                mock(TicketAssignmentRepository.class),
                mock(AgentWorkloadRepository.class),
                mock(AgentTransferHistoryRepository.class),
                mock(TenantUserRepository.class),
                mock(AgentProfileAndPresenceService.class),
                mock(TicketHistoryService.class),
                mock(TicketAuditService.class));

        var autoChoice = engine.selectBestCandidateForTicket(roster, "TECHNICAL", "HIGH", "AUTO", null);
        assertThat(autoChoice).isPresent();
        assertThat(autoChoice.get().agent().getUserId()).isEqualTo(agentB);

        var leastLoaded = engine.selectBestCandidateForTicket(roster, "TECHNICAL", "HIGH", "LEAST_LOADED", null);
        assertThat(leastLoaded).isPresent();
        assertThat(leastLoaded.get().agent().getUserId()).isEqualTo(agentC);

        var roundRobin = engine.selectBestCandidateForTicket(roster, "TECHNICAL", "HIGH", "ROUND_ROBIN", null);
        assertThat(roundRobin).isPresent();
        assertThat(roundRobin.get().agent().getUserId()).isEqualTo(agentC);
    }

    @Test
    void queuesTicketWhenNoAgentEligibleAndPreventsConcurrentDoubleClaim() {
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketAssignmentRepository assignRepo = mock(TicketAssignmentRepository.class);
        AgentWorkloadRepository workloadRepo = mock(AgentWorkloadRepository.class);
        AgentTransferHistoryRepository transferRepo = mock(AgentTransferHistoryRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        AgentProfileAndPresenceService profileService = mock(AgentProfileAndPresenceService.class);
        TicketHistoryService historyService = mock(TicketHistoryService.class);
        TicketAuditService auditService = mock(TicketAuditService.class);

        UUID ticketId = UUID.randomUUID();
        TicketEntity ticket = TicketEntity.builder()
                .id(ticketId)
                .ticketNumber("TKT-55101")
                .customerId(UUID.randomUUID())
                .departmentId(UUID.randomUUID())
                .categoryCode("TECHNICAL")
                .priority("HIGH")
                .status("OPEN")
                .subject("API outage")
                .version(1L)
                .createdAt(Instant.now().minusSeconds(30))
                .build();

        when(ticketRepo.findById(ticketId)).thenReturn(Optional.of(ticket));
        UUID busyAgentId = UUID.randomUUID();
        AgentRosterItemDto busyAgent = buildAgent(
                busyAgentId, "Busy Agent", "SUPPORT_AGENT", "BUSY", 5, 5, 1L, "TECHNICAL", true);
        when(profileService.listAgentRoster()).thenReturn(List.of(busyAgent));

        AgentRoutingEngineService engine = new AgentRoutingEngineService(
                ticketRepo, assignRepo, workloadRepo, transferRepo, userRepo, profileService, historyService, auditService);

        var queued = engine.assignTicket(ticketId, new RouteTicketRequest("AUTO", null, null, null), null);
        assertThat(queued.isQueuedWaitingForAgent()).isTrue();
        assertThat(queued.getAssignedAgentId()).isNull();

        // Simulate concurrent double-claim race where ticket was already claimed by another thread
        UUID claimantId = UUID.randomUUID();
        AgentRosterItemDto readyAgent = buildAgent(
                claimantId, "Claimant", "SUPPORT_AGENT", "AVAILABLE", 1, 5, 2L, "TECHNICAL", true);
        when(profileService.getAgentRosterItem(claimantId)).thenReturn(readyAgent);
        when(workloadRepo.incrementTicketLoadIfUnderLimit(eq(claimantId), eq(5), any())).thenReturn(1);
        when(ticketRepo.claimUnassignedTicket(eq(ticketId), eq(claimantId), any(), eq("ASSIGNED"), eq("CLAIM"), any()))
                .thenReturn(0); // lost atomic race

        AuthenticatedUserPrincipal actor = AuthenticatedUserPrincipal.builder()
                .userId(claimantId)
                .email("claimant@brand.com")
                .fullName("Claimant")
                .roles(List.of("SUPPORT_AGENT"))
                .functionalities(List.of())
                .entitlements(List.of())
                .build();

        assertThatThrownBy(() -> engine.claimUnassignedTicket(ticketId, actor))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getHttpStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(workloadRepo).decrementTicketLoad(eq(claimantId), any());

        // Succeeding atomic claim
        when(ticketRepo.claimUnassignedTicket(eq(ticketId), eq(claimantId), any(), eq("ASSIGNED"), eq("CLAIM"), any()))
                .thenReturn(1);
        var win = engine.claimUnassignedTicket(ticketId, actor);
        assertThat(win.getAssignedAgentId()).isEqualTo(claimantId);
        verify(assignRepo).save(any(TicketAssignmentEntity.class));
        verify(workloadRepo, org.mockito.Mockito.atLeast(2)).incrementTicketLoadIfUnderLimit(eq(claimantId), anyInt(), any());
    }
}
