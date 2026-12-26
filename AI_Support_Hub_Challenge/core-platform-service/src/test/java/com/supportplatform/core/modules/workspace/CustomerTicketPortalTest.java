package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CustomerCallbackRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CustomerResolutionFeedbackRequest;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCategoryEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCommentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.entity.TicketOutboundNotificationEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.SlaPolicyRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCallbackRequestRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCategoryRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCommentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketOutboundNotificationRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService;
import com.supportplatform.core.modules.workspace.service.CustomerPostCallNotificationService;
import com.supportplatform.core.modules.workspace.service.CustomerTicketPortalService;
import com.supportplatform.core.modules.workspace.service.TicketAttachmentService;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerTicketPortalTest {

    @Test
    void enforcesOwnershipHidesInternalNotesAndHandlesPostCallReplyCallbackCsatAndReopen() {
        CustomerRepository custRepo = mock(CustomerRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketCommentRepository commentRepo = mock(TicketCommentRepository.class);
        TicketCategoryRepository catRepo = mock(TicketCategoryRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        SlaPolicyRepository slaRepo = mock(SlaPolicyRepository.class);
        TicketCallbackRequestRepository cbRepo = mock(TicketCallbackRequestRepository.class);
        TicketOutboundNotificationRepository notifRepo = mock(TicketOutboundNotificationRepository.class);
        TicketAttachmentService attachSvc = mock(TicketAttachmentService.class);
        TicketHistoryService historySvc = mock(TicketHistoryService.class);
        TicketAuditService auditSvc = mock(TicketAuditService.class);
        AgentRoutingEngineService routingSvc = mock(AgentRoutingEngineService.class);

        CustomerPostCallNotificationService notifSvc = new CustomerPostCallNotificationService(notifRepo, custRepo);
        CustomerTicketPortalService portal = new CustomerTicketPortalService(
                custRepo, ticketRepo, commentRepo, catRepo, userRepo, convRepo, msgRepo,
                slaRepo, cbRepo, attachSvc, historySvc, auditSvc, notifSvc, routingSvc);

        UUID ownerId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();

        CustomerEntity owner = CustomerEntity.builder()
                .id(ownerId).internalCode("CUST-1").fullName("Charan Caller")
                .primaryPhone("+919876543210").primaryEmail("charan@example.com")
                .verificationStatus("OTP_VERIFIED").build();
        CustomerEntity other = CustomerEntity.builder()
                .id(attackerId).internalCode("CUST-2").fullName("Other User")
                .primaryPhone("+919000000000").verificationStatus("UNVERIFIED").build();

        TicketEntity ticket = TicketEntity.builder()
                .id(UUID.randomUUID())
                .ticketNumber("TKT-88123")
                .customerId(ownerId)
                .departmentId(UUID.randomUUID())
                .categoryCode("BILLING")
                .sourceChannel("WEB_VOICE_CHAT")
                .priority("HIGH")
                .status("WAITING_FOR_CUSTOMER")
                .subject("Refund not credited after call")
                .assignedAgentId(agentId)
                .customerUnreadUpdates(1)
                .createdAt(Instant.now().minusSeconds(600))
                .updatedAt(Instant.now().minusSeconds(60))
                .build();

        when(custRepo.findById(ownerId)).thenReturn(Optional.of(owner));
        when(custRepo.findFirstByHandle("+919876543210")).thenReturn(Optional.of(owner));
        when(custRepo.findFirstByHandle("+919000000000")).thenReturn(Optional.of(other));
        when(ticketRepo.findByCustomerIdAndTicketNumberIgnoreCase(ownerId, "TKT-88123")).thenReturn(Optional.of(ticket));
        when(ticketRepo.findByCustomerIdAndTicketNumberIgnoreCase(attackerId, "TKT-88123")).thenReturn(Optional.empty());
        when(ticketRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(catRepo.findByCodeIgnoreCase("BILLING")).thenReturn(Optional.of(
                TicketCategoryEntity.builder().code("BILLING").name("Billing & Refunds").build()));
        when(attachSvc.listAttachments(ticket.getId())).thenReturn(List.of());
        when(cbRepo.findByTicketIdOrderByCreatedAtDesc(ticket.getId())).thenReturn(List.of());
        when(notifRepo.findByTicketIdOrderByCreatedAtDesc(ticket.getId())).thenReturn(List.of());
        when(commentRepo.findByTicketIdOrderByCreatedAtAsc(ticket.getId())).thenReturn(List.of(
                TicketCommentEntity.builder()
                        .id(UUID.randomUUID()).ticketId(ticket.getId())
                        .authorRole("SUPPORT_AGENT").authorName("Priya Agent")
                        .body("SECRET INTERNAL NOTE: Suspect fraud check").isInternal(true)
                        .createdAt(Instant.now().minusSeconds(120)).build(),
                TicketCommentEntity.builder()
                        .id(UUID.randomUUID()).ticketId(ticket.getId())
                        .authorRole("SUPPORT_AGENT").authorName("Priya Agent")
                        .body("Please share your UPI UTR reference number.").isInternal(false)
                        .createdAt(Instant.now().minusSeconds(60)).build()
        ));

        // 1. Cross-customer IDOR blocked
        assertThatThrownBy(() -> portal.getMyTicketDetail("+919000000000", "TKT-88123"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND));

        // 2. Owner views ticket -> internal note strictly hidden, unread cleared
        var detail = portal.getMyTicketDetail("+919876543210", "TKT-88123");
        assertThat(ticket.getCustomerUnreadUpdates()).isZero();
        assertThat(detail.getTimeline()).hasSize(1);
        assertThat(detail.getTimeline().get(0).getContent()).doesNotContain("SECRET INTERNAL NOTE");

        // 3. Customer replies -> status moves WAITING_FOR_CUSTOMER -> IN_PROGRESS + agentUnread flagged
        portal.submitCustomerReply("+919876543210", "TKT-88123", "My UTR is 432198765432.");
        assertThat(ticket.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(ticket.getAgentUnreadCustomerReply()).isTrue();

        // 4. Customer requests callback
        portal.requestCallback("+919876543210", "TKT-88123",
                new CustomerCallbackRequest("+919876543210", "EVENING_17_21", "Call after 6pm"));
        verify(cbRepo).save(any());

        // 5. Resolved -> CSAT confirm closes, then Reopen brings back to IN_PROGRESS
        ticket.setStatus("RESOLVED");
        portal.submitResolutionFeedback("+919876543210", "TKT-88123",
                new CustomerResolutionFeedbackRequest(true, 5, "Quick refund!"));
        assertThat(ticket.getStatus()).isEqualTo("CLOSED");
        assertThat(ticket.getCsatRating()).isEqualTo(5);

        portal.submitResolutionFeedback("+919876543210", "TKT-88123",
                new CustomerResolutionFeedbackRequest(false, null, "Amount still pending"));
        assertThat(ticket.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(ticket.getResolvedAt()).isNull();

        // 6. Outbound notifications create Portal + Email + WhatsApp alerts
        notifSvc.notifyCustomerOnAgentUpdate("charanbrand", ticket, "Priya Agent", "Checking UTR now", "WAITING_FOR_CUSTOMER");
        verify(notifRepo, atLeast(3)).save(any(TicketOutboundNotificationEntity.class));
    }
}
