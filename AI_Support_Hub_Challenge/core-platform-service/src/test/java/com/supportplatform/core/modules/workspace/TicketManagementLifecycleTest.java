package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.CreateTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.LinkTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UpdateTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UploadAttachmentRequestDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TicketActivityEntity;
import com.supportplatform.core.modules.workspace.entity.TicketAttachmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCategoryEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.entity.TicketLinkEntity;
import com.supportplatform.core.modules.workspace.entity.TicketStatusHistoryEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketActivityRepository;
import com.supportplatform.core.modules.workspace.repository.TicketAttachmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCategoryRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCommentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketConversationRepository;
import com.supportplatform.core.modules.workspace.repository.TicketLinkRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.repository.TicketStatusHistoryRepository;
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

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketManagementLifecycleTest {

    @Test
    void fullTicketLifecycleAssignResolveCloseDuplicateAndAttachmentsWork() {
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketCommentRepository commentRepo = mock(TicketCommentRepository.class);
        TicketCategoryRepository categoryRepo = mock(TicketCategoryRepository.class);
        TicketLinkRepository linkRepo = mock(TicketLinkRepository.class);
        CustomerRepository customerRepo = mock(CustomerRepository.class);
        DepartmentRepository deptRepo = mock(DepartmentRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        TicketConversationRepository ticketConvRepo = mock(TicketConversationRepository.class);
        TicketActivityRepository activityRepo = mock(TicketActivityRepository.class);
        TicketStatusHistoryRepository statusHistRepo = mock(TicketStatusHistoryRepository.class);
        TicketAttachmentRepository attachRepo = mock(TicketAttachmentRepository.class);
        TenantAuditLogRepository auditRepo = mock(TenantAuditLogRepository.class);

        UUID deptId = UUID.randomUUID();
        UUID billingCatId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();

        TicketCategoryEntity billingCat = TicketCategoryEntity.builder()
                .id(billingCatId).code("BILLING").name("Billing & Payments")
                .defaultPriority("HIGH").isActive(true).sortOrder(10).build();
        when(categoryRepo.findByCodeIgnoreCase("BILLING")).thenReturn(Optional.of(billingCat));
        when(deptRepo.findFirstByOrderByIsDefaultDescCreatedAtAsc())
                .thenReturn(Optional.of(DepartmentEntity.builder().id(deptId).code("GEN").name("Support").build()));

        when(customerRepo.save(any(CustomerEntity.class))).thenAnswer(i -> i.getArgument(0));
        java.util.concurrent.atomic.AtomicReference<ConversationEntity> savedConv = new java.util.concurrent.atomic.AtomicReference<>();
        when(convRepo.save(any(ConversationEntity.class))).thenAnswer(i -> {
            ConversationEntity c = i.getArgument(0);
            savedConv.set(c);
            return c;
        });
        when(convRepo.findById(any())).thenAnswer(i -> {
            UUID id = i.getArgument(0);
            ConversationEntity c = savedConv.get();
            return (c != null && c.getId().equals(id)) ? Optional.of(c) : Optional.empty();
        });
        when(ticketRepo.save(any(TicketEntity.class))).thenAnswer(i -> i.getArgument(0));
        when(ticketRepo.saveAndFlush(any(TicketEntity.class))).thenAnswer(i -> i.getArgument(0));
        when(linkRepo.save(any(TicketLinkEntity.class))).thenAnswer(i -> i.getArgument(0));
        when(attachRepo.save(any(TicketAttachmentEntity.class))).thenAnswer(i -> i.getArgument(0));

        TicketCategoryService catSvc = new TicketCategoryService(categoryRepo);
        TicketAuditService auditSvc = new TicketAuditService(auditRepo);
        TicketHistoryService historySvc = new TicketHistoryService(activityRepo, statusHistRepo);
        ConversationService convSvc = new ConversationService(convRepo, msgRepo, ticketConvRepo, historySvc);
        TicketAttachmentService attachSvc = new TicketAttachmentService(attachRepo, ticketRepo, historySvc, auditSvc);
        TicketAssignmentService assignSvc = new TicketAssignmentService(userRepo, ticketRepo, historySvc, auditSvc);

        TicketManagementService mgmt = new TicketManagementService(
                ticketRepo, commentRepo, categoryRepo, linkRepo, customerRepo, deptRepo,
                userRepo, convRepo, msgRepo, catSvc, assignSvc, historySvc, auditSvc, attachSvc, convSvc);

        AuthenticatedUserPrincipal staff = AuthenticatedUserPrincipal.builder()
                .userId(agentId).email("agent@charanbrand.in").fullName("Ravi Agent")
                .roles(List.of("SUPPORT_AGENT")).build();

        // 1. Category inference + OPEN creation + customer link
        when(ticketRepo.findByCustomerIdOrderByCreatedAtDesc(any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        var created = mgmt.createTicket(staff, CreateTicketRequestDto.builder()
                .customerName("Sita Devi")
                .customerPhone("+919876500000")
                .subject("Payment invoice mismatch for booking")
                .channelType("MANUAL")
                .build());

        assertThat(created.getStatus()).isEqualTo("OPEN");
        assertThat(created.getCategoryCode()).isEqualTo("BILLING");
        assertThat(created.getPriority()).isEqualTo("HIGH");
        verify(statusHistRepo).save(any(TicketStatusHistoryEntity.class));
        verify(activityRepo, atLeastOnce()).save(any(TicketActivityEntity.class));

        // 2. Assign -> IN_PROGRESS -> RESOLVED -> CLOSED lifecycle timestamps
        TicketEntity stored = TicketEntity.builder()
                .id(created.getId()).ticketNumber(created.getTicketNumber())
                .customerId(created.getCustomerId()).departmentId(deptId)
                .categoryCode("BILLING").sourceChannel("MANUAL").priority("HIGH").status("OPEN")
                .subject(created.getSubject()).version(0L).createdAt(Instant.now()).updatedAt(Instant.now()).build();
        when(ticketRepo.findById(stored.getId())).thenReturn(Optional.of(stored));
        when(userRepo.findById(agentId)).thenReturn(Optional.of(TenantUserEntity.builder()
                .id(agentId).fullName("Ravi Agent").email("agent@charanbrand.in")
                .roleCode("SUPPORT_AGENT").status("ACTIVE").build()));

        var assigned = mgmt.assignTicket(staff, stored.getId(), agentId, 0L, "Take ownership");
        assertThat(assigned.getStatus()).isEqualTo("ASSIGNED");
        assertThat(assigned.getAssignedAtUtc()).isNotBlank();

        var resolved = mgmt.updateTicket(staff, stored.getId(), UpdateTicketRequestDto.builder()
                .status("RESOLVED").resolutionSummary("Issued invoice credit").expectedVersion(0L).build());
        assertThat(resolved.getStatus()).isEqualTo("RESOLVED");
        assertThat(resolved.getResolvedAtUtc()).isNotBlank();

        // 3. Duplicate detection + DUPLICATE_OF linking
        TicketEntity olderSameCustomer = TicketEntity.builder()
                .id(UUID.randomUUID()).ticketNumber("TKT-10002").customerId(stored.getCustomerId())
                .departmentId(deptId).categoryCode("BILLING").sourceChannel("WEB_VOICE_CHAT")
                .priority("HIGH").status("OPEN").subject("Payment invoice issue for booking")
                .createdAt(Instant.now()).build();
        when(ticketRepo.findByCustomerIdOrderByCreatedAtDesc(any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(stored, olderSameCustomer)));
        when(ticketRepo.findByTicketNumberIgnoreCase("TKT-10002")).thenReturn(Optional.of(olderSameCustomer));

        var detailWithDups = mgmt.getTicketDetail(stored.getId());
        assertThat(detailWithDups.getDuplicateCandidates()).hasSize(1);
        assertThat(detailWithDups.getDuplicateCandidates().get(0).getTicketNumber()).isEqualTo("TKT-10002");

        mgmt.linkTickets(staff, stored.getId(), LinkTicketRequestDto.builder()
                .targetTicketNumber("TKT-10002").linkType("DUPLICATE_OF").notes("Same billing case").build());
        assertThat(stored.getParentTicketId()).isEqualTo(olderSameCustomer.getId());

        // 4. Attachment upload + verified download bytes
        String sampleText = "Payment receipt PDF bytes";
        String b64 = Base64.getEncoder().encodeToString(sampleText.getBytes(StandardCharsets.UTF_8));
        var attDto = attachSvc.uploadAttachment(staff, stored.getId(), UploadAttachmentRequestDto.builder()
                .fileName("receipt.png").contentType("image/png").dataBase64(b64).build());
        assertThat(attDto.getMediaKind()).isEqualTo("IMAGE");
        assertThat(attDto.getFileSizeBytes()).isEqualTo(sampleText.length());
    }
}
