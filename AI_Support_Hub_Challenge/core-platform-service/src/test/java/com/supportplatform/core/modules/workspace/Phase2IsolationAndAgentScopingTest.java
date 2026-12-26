package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.global.security.JwtTokenProvider;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AddTicketCommentRequestDto;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCategoryRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCommentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketLinkRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationService;
import com.supportplatform.core.modules.workspace.service.TicketAssignmentService;
import com.supportplatform.core.modules.workspace.service.TicketAttachmentService;
import com.supportplatform.core.modules.workspace.service.TicketAuditService;
import com.supportplatform.core.modules.workspace.service.TicketCategoryService;
import com.supportplatform.core.modules.workspace.service.TicketHistoryService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Phase2IsolationAndAgentScopingTest {

    @Test
    void supportAgentCannotViewOrCommentOnAnotherAgentsTicket_andQueueIsScoped() {
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketCommentRepository commentRepo = mock(TicketCommentRepository.class);
        TicketCategoryRepository categoryRepo = mock(TicketCategoryRepository.class);
        TicketLinkRepository linkRepo = mock(TicketLinkRepository.class);
        CustomerRepository customerRepo = mock(CustomerRepository.class);
        DepartmentRepository deptRepo = mock(DepartmentRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        TicketCategoryService categoryService = mock(TicketCategoryService.class);
        TicketAssignmentService assignmentService = mock(TicketAssignmentService.class);
        TicketHistoryService historyService = mock(TicketHistoryService.class);
        TicketAuditService auditService = mock(TicketAuditService.class);
        TicketAttachmentService attachmentService = mock(TicketAttachmentService.class);
        ConversationService conversationService = mock(ConversationService.class);

        TicketManagementService mgmt = new TicketManagementService(
                ticketRepo, commentRepo, categoryRepo, linkRepo, customerRepo, deptRepo, userRepo,
                convRepo, msgRepo, categoryService, assignmentService,
                historyService, auditService, attachmentService, conversationService);

        UUID agentAId = UUID.randomUUID();
        UUID agentBId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();

        TicketEntity ticketAssignedToB = TicketEntity.builder()
                .id(ticketId)
                .ticketNumber("TKT-50001")
                .customerId(UUID.randomUUID())
                .assignedAgentId(agentBId)
                .subject("Hotel reservation billing inquiry")
                .status("ASSIGNED")
                .priority("HIGH")
                .version(1L)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        when(ticketRepo.findById(ticketId)).thenReturn(Optional.of(ticketAssignedToB));

        AuthenticatedUserPrincipal agentA = AuthenticatedUserPrincipal.builder()
                .userId(agentAId)
                .userScope("TENANT")
                .organizationId(orgId)
                .tenantKey("abc_ecommerce")
                .tenantSchema("tenant_abc_ecommerce")
                .email("agenta@abc.com")
                .fullName("Agent A")
                .roles(List.of("SUPPORT_AGENT"))
                .functionalities(List.of("TICKET_QUEUE_VIEW", "TICKET_WORK_ASSIGNED"))
                .build();

        ApiException viewEx = assertThrows(ApiException.class,
                () -> mgmt.getTicketDetail(agentA, ticketId));
        assertEquals(HttpStatus.FORBIDDEN, viewEx.getHttpStatus());

        ApiException commentEx = assertThrows(ApiException.class,
                () -> mgmt.addComment(agentA, ticketId,
                        AddTicketCommentRequestDto.builder().body("Trying unauthorized access").isInternal(true).build()));
        assertEquals(HttpStatus.FORBIDDEN, commentEx.getHttpStatus());

        when(ticketRepo.searchTickets(eq("MINE_OR_UNASSIGNED"), eq(agentAId), any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        mgmt.listTickets(agentA, "ALL", "ALL", "ALL", "ALL", null, 0, 20);
        verify(ticketRepo).searchTickets(eq("MINE_OR_UNASSIGNED"), eq(agentAId), any(), any(), any(), any(), any(Pageable.class));

        AuthenticatedUserPrincipal supervisor = AuthenticatedUserPrincipal.builder()
                .userId(UUID.randomUUID())
                .userScope("TENANT")
                .organizationId(orgId)
                .tenantKey("abc_ecommerce")
                .tenantSchema("tenant_abc_ecommerce")
                .email("supervisor@abc.com")
                .fullName("Supervisor")
                .roles(List.of("SUPERVISOR"))
                .functionalities(List.of("TICKET_QUEUE_VIEW", "TEAM_QUEUE_MONITOR", "TICKET_REASSIGN"))
                .build();

        when(linkRepo.findBySourceTicketIdOrTargetTicketIdOrderByCreatedAtDesc(ticketId, ticketId)).thenReturn(List.of());
        when(commentRepo.findByTicketIdOrderByCreatedAtAsc(ticketId)).thenReturn(List.of());
        when(conversationService.listMergedMessages(any(), any())).thenReturn(List.of());
        when(historyService.listActivities(ticketId)).thenReturn(List.of());
        when(historyService.listStatusHistory(ticketId)).thenReturn(List.of());
        when(attachmentService.listAttachments(ticketId)).thenReturn(List.of());
        when(conversationService.listLinkedConversations(any(), any())).thenReturn(List.of());
        when(ticketRepo.findByCustomerIdOrderByCreatedAtDesc(any(), any())).thenReturn(new PageImpl<>(List.of()));

        var detail = mgmt.getTicketDetail(supervisor, ticketId);
        assertThat(detail.getTicketNumber()).isEqualTo("TKT-50001");
    }

    @Test
    void jwtTokenCarriesVerifiedTenantClaimsAndPermissions() {
        JwtTokenProvider provider = new JwtTokenProvider(
                "test-enterprise-zero-trust-jwt-secret-key-2026-at-least-32-chars",
                15L);

        UUID orgAbc = UUID.randomUUID();
        AuthenticatedUserPrincipal principal = AuthenticatedUserPrincipal.builder()
                .userId(UUID.randomUUID())
                .userScope("TENANT")
                .organizationId(orgAbc)
                .tenantKey("abc_ecommerce")
                .tenantSchema("tenant_abc_ecommerce")
                .email("agent@abc.com")
                .fullName("ABC Agent")
                .roles(List.of("SUPPORT_AGENT"))
                .functionalities(List.of("TICKET_QUEUE_VIEW", "TICKET_WORK_ASSIGNED"))
                .entitlements(List.of("OMNICHANNEL_CHAT"))
                .build();

        String jwt = provider.generateAccessToken(principal);
        AuthenticatedUserPrincipal verified = provider.parseAndVerifyToken(jwt);

        assertThat(verified.getOrganizationId()).isEqualTo(orgAbc);
        assertThat(verified.getTenantKey()).isEqualTo("abc_ecommerce");
        assertThat(verified.getTenantSchema()).isEqualTo("tenant_abc_ecommerce");
        assertThat(verified.getRoles()).containsExactly("SUPPORT_AGENT");
        assertThat(verified.getFunctionalities()).containsExactlyInAnyOrder("TICKET_QUEUE_VIEW", "TICKET_WORK_ASSIGNED");
    }
}
