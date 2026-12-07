package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AddTicketCommentRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ApprovalDecisionRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ApprovalRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ConversationMessageDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.CreateTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketCommentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketDetailDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UpdateTicketRequestDto;
import com.supportplatform.core.modules.workspace.entity.ApprovalRequestEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCommentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ApprovalRequestRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCommentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 100% JPA Repository-backed Agent Ticket Workspace & Supervisor Approval Service.
 * Uses Hibernate @Version optimistic locking + TenantContextHolder schema switching.
 */
@Service
@RequiredArgsConstructor
public class TicketAndApprovalService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> VALID_STATUSES = Set.of(
            "NEW", "OPEN", "IN_PROGRESS", "WAITING_FOR_CUSTOMER",
            "WAITING_FOR_APPROVAL", "WAITING_FOR_EXTERNAL_SYSTEM", "RESOLVED", "CLOSED");
    private static final Set<String> VALID_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");

    private final TicketRepository ticketRepository;
    private final TicketCommentRepository commentRepository;
    private final CustomerRepository customerRepository;
    private final DepartmentRepository departmentRepository;
    private final TenantUserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository conversationMessageRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final TenantAuditLogRepository auditLogRepository;

    @Transactional(readOnly = true)
    public PagedResponse<TicketSummaryDto> listTickets(
            AuthenticatedUserPrincipal principal, String queueFilter, String status, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        boolean hasStatus = status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status);
        String normalizedStatus = hasStatus ? status.trim().toUpperCase() : null;

        Page<TicketEntity> ticketPage;
        if ("MINE".equalsIgnoreCase(queueFilter)) {
            ticketPage = hasStatus
                    ? ticketRepository.findByAssignedAgentIdAndStatusOrderByUpdatedAtDesc(principal.getUserId(), normalizedStatus, pageable)
                    : ticketRepository.findByAssignedAgentIdOrderByUpdatedAtDesc(principal.getUserId(), pageable);
        } else if ("UNASSIGNED".equalsIgnoreCase(queueFilter)) {
            ticketPage = hasStatus
                    ? ticketRepository.findByAssignedAgentIdIsNullAndStatusOrderByUpdatedAtDesc(normalizedStatus, pageable)
                    : ticketRepository.findByAssignedAgentIdIsNullOrderByUpdatedAtDesc(pageable);
        } else {
            ticketPage = hasStatus
                    ? ticketRepository.findByStatusOrderByUpdatedAtDesc(normalizedStatus, pageable)
                    : ticketRepository.findAllByOrderByUpdatedAtDesc(pageable);
        }

        List<TicketSummaryDto> items = ticketPage.getContent().stream().map(this::toSummaryDto).toList();
        return PagedResponse.of(ticketPage, items);
    }

    @Transactional(readOnly = true)
    public TicketDetailDto getTicketDetail(AuthenticatedUserPrincipal principal, UUID ticketId) {
        TicketEntity t = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));
        return toDetailDto(t);
    }

    @Transactional
    public TicketDetailDto createTicket(AuthenticatedUserPrincipal principal, CreateTicketRequestDto req) {
        CustomerEntity customer = customerRepository.save(CustomerEntity.builder()
                .id(UUID.randomUUID())
                .internalCode("CUS-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase())
                .fullName(req.getCustomerName().trim())
                .primaryPhone(req.getCustomerPhone())
                .primaryEmail(req.getCustomerEmail())
                .verificationStatus("SESSION_VERIFIED")
                .build());

        UUID deptId = req.getDepartmentId();
        if (deptId == null) {
            deptId = departmentRepository.findFirstByOrderByIsDefaultDescCreatedAtAsc()
                    .map(DepartmentEntity::getId)
                    .orElseThrow(() -> new ApiException("No support department configured.", HttpStatus.BAD_REQUEST));
        }

        String channelType = req.getChannelType() != null && !req.getChannelType().isBlank()
                ? req.getChannelType().trim().toUpperCase() : "WEB_TEXT_CHAT";

        ConversationEntity conv = conversationRepository.save(ConversationEntity.builder()
                .id(UUID.randomUUID())
                .customerId(customer.getId())
                .channelType(channelType)
                .status("OPEN")
                .aiHandled(false)
                .summary(req.getSubject().trim())
                .build());

        String priority = req.getPriority() != null && VALID_PRIORITIES.contains(req.getPriority().trim().toUpperCase())
                ? req.getPriority().trim().toUpperCase() : "MEDIUM";
        String ticketNumber = "TKT-" + (10000 + SECURE_RANDOM.nextInt(89999));

        TicketEntity ticket = ticketRepository.save(TicketEntity.builder()
                .id(UUID.randomUUID())
                .ticketNumber(ticketNumber)
                .customerId(customer.getId())
                .conversationId(conv.getId())
                .departmentId(deptId)
                .priority(priority)
                .status("NEW")
                .subject(req.getSubject().trim())
                .build());

        if (req.getInitialMessage() != null && !req.getInitialMessage().isBlank()) {
            conversationMessageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(conv.getId())
                    .senderType("CUSTOMER")
                    .senderName(customer.getFullName())
                    .channelType(channelType)
                    .content(req.getInitialMessage().trim())
                    .build());
        }

        writeAudit(principal, "TICKET_CREATED", ticketNumber, "Manual ticket created for " + customer.getFullName());
        return toDetailDto(ticket);
    }

    @Transactional
    public TicketDetailDto claimTicket(AuthenticatedUserPrincipal principal, UUID ticketId, Long expectedVersion) {
        TicketEntity ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));

        if (expectedVersion != null && !expectedVersion.equals(ticket.getVersion())) {
            throw new ApiException("Ticket was modified by another agent. Please refresh the queue.", HttpStatus.CONFLICT);
        }
        if (ticket.getAssignedAgentId() != null && !ticket.getAssignedAgentId().equals(principal.getUserId())) {
            throw new ApiException("Ticket was already claimed by another agent.", HttpStatus.CONFLICT);
        }

        ticket.setAssignedAgentId(principal.getUserId());
        if ("NEW".equals(ticket.getStatus())) {
            ticket.setStatus("OPEN");
        }
        TicketEntity saved = ticketRepository.saveAndFlush(ticket);
        writeAudit(principal, "TICKET_CLAIMED", saved.getTicketNumber(), "Claimed by " + principal.getFullName());
        return toDetailDto(saved);
    }

    @Transactional
    public TicketDetailDto updateTicket(AuthenticatedUserPrincipal principal, UUID ticketId, UpdateTicketRequestDto req) {
        TicketEntity ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));

        if (req.getExpectedVersion() != null && !req.getExpectedVersion().equals(ticket.getVersion())) {
            throw new ApiException("Ticket version conflict. Please refresh.", HttpStatus.CONFLICT);
        }
        if (req.getStatus() != null) {
            String next = req.getStatus().trim().toUpperCase();
            if (!VALID_STATUSES.contains(next)) {
                throw new ApiException("Invalid ticket status: " + next, HttpStatus.BAD_REQUEST);
            }
            ticket.setStatus(next);
        }
        if (req.getPriority() != null) {
            String nextP = req.getPriority().trim().toUpperCase();
            if (!VALID_PRIORITIES.contains(nextP)) {
                throw new ApiException("Invalid ticket priority: " + nextP, HttpStatus.BAD_REQUEST);
            }
            ticket.setPriority(nextP);
        }
        if (req.getAssignedAgentId() != null) {
            ticket.setAssignedAgentId(req.getAssignedAgentId());
        }
        if (req.getResolutionSummary() != null) {
            ticket.setResolutionSummary(req.getResolutionSummary().trim());
        }

        TicketEntity saved = ticketRepository.saveAndFlush(ticket);
        writeAudit(principal, "TICKET_UPDATED", saved.getTicketNumber(),
                "status=" + saved.getStatus() + ", priority=" + saved.getPriority());
        return toDetailDto(saved);
    }

    @Transactional
    public TicketDetailDto addTicketComment(AuthenticatedUserPrincipal principal, UUID ticketId, AddTicketCommentRequestDto req) {
        TicketEntity ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));
        boolean isInternal = Boolean.TRUE.equals(req.getIsInternal());
        String role = principal.getRoles() != null && !principal.getRoles().isEmpty() ? principal.getRoles().get(0) : "SUPPORT_AGENT";

        commentRepository.save(TicketCommentEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .authorId(principal.getUserId().toString())
                .authorRole(role)
                .authorName(principal.getFullName())
                .body(req.getBody().trim())
                .isInternal(isInternal)
                .channelType("WEB_TEXT_CHAT")
                .build());

        if (!isInternal && ticket.getConversationId() != null) {
            conversationMessageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(ticket.getConversationId())
                    .senderType("AGENT")
                    .senderId(principal.getUserId().toString())
                    .senderName(principal.getFullName())
                    .channelType("WEB_TEXT_CHAT")
                    .content(req.getBody().trim())
                    .build());
        }

        ticket.setUpdatedAt(Instant.now());
        ticketRepository.save(ticket);
        return toDetailDto(ticket);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ApprovalRequestDto> listApprovals(AuthenticatedUserPrincipal principal, String status, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<ApprovalRequestEntity> approvalPage = (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status))
                ? approvalRepository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase(), pageable)
                : approvalRepository.findAllByOrderByCreatedAtDesc(pageable);

        List<ApprovalRequestDto> items = approvalPage.getContent().stream().map(this::toApprovalDto).toList();
        return PagedResponse.of(approvalPage, items);
    }

    @Transactional
    public ApprovalRequestDto decideApproval(
            AuthenticatedUserPrincipal principal, UUID approvalId, ApprovalDecisionRequestDto req) {
        String decision = req.getDecision().trim().toUpperCase();
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) {
            throw new ApiException("Decision must be APPROVED or REJECTED.", HttpStatus.BAD_REQUEST);
        }

        ApprovalRequestEntity entity = approvalRepository.findById(approvalId)
                .orElseThrow(() -> new ApiException("Approval request not found.", HttpStatus.NOT_FOUND));

        if (!"PENDING".equals(entity.getStatus())) {
            throw new ApiException("Approval request was already decided (" + entity.getStatus() + ").", HttpStatus.CONFLICT);
        }
        if (req.getExpectedVersion() != null && !req.getExpectedVersion().equals(entity.getVersion())) {
            throw new ApiException("Approval request version conflict.", HttpStatus.CONFLICT);
        }

        entity.setStatus(decision);
        entity.setDecidedByUserId(principal.getUserId());
        entity.setDecidedByName(principal.getFullName());
        entity.setDecisionReason(req.getDecisionReason().trim());
        ApprovalRequestEntity saved = approvalRepository.saveAndFlush(entity);

        writeAudit(principal, "HIGH_RISK_ACTION_" + decision, "approval:" + approvalId,
                "Reason: " + req.getDecisionReason().trim());
        return toApprovalDto(saved);
    }

    private TicketSummaryDto toSummaryDto(TicketEntity t) {
        CustomerEntity c = customerRepository.findById(t.getCustomerId()).orElse(null);
        DepartmentEntity d = departmentRepository.findById(t.getDepartmentId()).orElse(null);
        TenantUserEntity agent = t.getAssignedAgentId() != null ? userRepository.findById(t.getAssignedAgentId()).orElse(null) : null;
        ConversationEntity conv = t.getConversationId() != null ? conversationRepository.findById(t.getConversationId()).orElse(null) : null;

        String handle = c == null ? "—"
                : (c.getPrimaryPhone() != null ? c.getPrimaryPhone()
                : (c.getPrimaryEmail() != null ? c.getPrimaryEmail() : c.getInternalCode()));

        return TicketSummaryDto.builder()
                .id(t.getId())
                .ticketNumber(t.getTicketNumber())
                .subject(t.getSubject())
                .status(t.getStatus())
                .priority(t.getPriority())
                .channelType(conv != null ? conv.getChannelType() : "WEB_TEXT_CHAT")
                .customerName(c != null ? c.getFullName() : "Customer")
                .customerHandle(handle)
                .departmentName(d != null ? d.getName() : "Support")
                .assignedAgentId(t.getAssignedAgentId())
                .assignedAgentName(agent != null ? agent.getFullName() : null)
                .version(t.getVersion())
                .createdAtUtc(t.getCreatedAt() != null ? t.getCreatedAt().toString() : null)
                .updatedAtUtc(t.getUpdatedAt() != null ? t.getUpdatedAt().toString() : null)
                .build();
    }

    private TicketDetailDto toDetailDto(TicketEntity t) {
        CustomerEntity c = customerRepository.findById(t.getCustomerId()).orElse(null);
        DepartmentEntity d = departmentRepository.findById(t.getDepartmentId()).orElse(null);
        TenantUserEntity agent = t.getAssignedAgentId() != null ? userRepository.findById(t.getAssignedAgentId()).orElse(null) : null;
        ConversationEntity conv = t.getConversationId() != null ? conversationRepository.findById(t.getConversationId()).orElse(null) : null;

        List<TicketCommentDto> comments = commentRepository.findByTicketIdOrderByCreatedAtAsc(t.getId()).stream()
                .map(cm -> TicketCommentDto.builder()
                        .id(cm.getId())
                        .authorName(cm.getAuthorName())
                        .authorRole(cm.getAuthorRole())
                        .body(cm.getBody())
                        .isInternal(cm.getIsInternal())
                        .channelType(cm.getChannelType())
                        .createdAtUtc(cm.getCreatedAt() != null ? cm.getCreatedAt().toString() : null)
                        .build())
                .toList();

        List<ConversationMessageDto> messages = t.getConversationId() == null ? List.of()
                : conversationMessageRepository.findByConversationIdOrderByCreatedAtAsc(t.getConversationId()).stream()
                .map(m -> ConversationMessageDto.builder()
                        .id(m.getId())
                        .senderType(m.getSenderType())
                        .senderName(m.getSenderName() != null ? m.getSenderName() : m.getSenderType())
                        .channelType(m.getChannelType())
                        .content(m.getContent())
                        .createdAtUtc(m.getCreatedAt() != null ? m.getCreatedAt().toString() : null)
                        .build())
                .toList();

        return TicketDetailDto.builder()
                .id(t.getId())
                .ticketNumber(t.getTicketNumber())
                .subject(t.getSubject())
                .status(t.getStatus())
                .priority(t.getPriority())
                .channelType(conv != null ? conv.getChannelType() : "WEB_TEXT_CHAT")
                .customerId(t.getCustomerId())
                .customerName(c != null ? c.getFullName() : "Customer")
                .customerEmail(c != null ? c.getPrimaryEmail() : null)
                .customerPhone(c != null ? c.getPrimaryPhone() : null)
                .customerVerificationStatus(c != null ? c.getVerificationStatus() : "UNVERIFIED")
                .departmentId(t.getDepartmentId())
                .departmentName(d != null ? d.getName() : "Support")
                .assignedAgentId(t.getAssignedAgentId())
                .assignedAgentName(agent != null ? agent.getFullName() : null)
                .resolutionSummary(t.getResolutionSummary())
                .conversationSummary(conv != null ? conv.getSummary() : null)
                .version(t.getVersion())
                .comments(comments)
                .conversationMessages(messages)
                .createdAtUtc(t.getCreatedAt() != null ? t.getCreatedAt().toString() : null)
                .updatedAtUtc(t.getUpdatedAt() != null ? t.getUpdatedAt().toString() : null)
                .build();
    }

    private ApprovalRequestDto toApprovalDto(ApprovalRequestEntity a) {
        CustomerEntity c = a.getCustomerId() != null ? customerRepository.findById(a.getCustomerId()).orElse(null) : null;
        return ApprovalRequestDto.builder()
                .id(a.getId())
                .ticketId(a.getTicketId())
                .conversationId(a.getConversationId())
                .customerName(c != null ? c.getFullName() : "Customer")
                .toolName(a.getToolName())
                .riskLevel(a.getRiskLevel())
                .actionSummary(a.getActionSummary())
                .sanitizedPayload(a.getSanitizedPayload())
                .status(a.getStatus())
                .decidedByName(a.getDecidedByName())
                .decisionReason(a.getDecisionReason())
                .version(a.getVersion())
                .createdAtUtc(a.getCreatedAt() != null ? a.getCreatedAt().toString() : null)
                .updatedAtUtc(a.getUpdatedAt() != null ? a.getUpdatedAt().toString() : null)
                .build();
    }

    private void writeAudit(AuthenticatedUserPrincipal actor, String action, String resource, String details) {
        auditLogRepository.save(TenantAuditLogEntity.builder()
                .id(UUID.randomUUID())
                .actorId(actor.getUserId().toString())
                .actorRole(actor.getRoles() != null && !actor.getRoles().isEmpty() ? actor.getRoles().get(0) : "SUPPORT_AGENT")
                .actionType(action)
                .targetResource(resource)
                .outcome("SUCCEEDED")
                .traceId(MDC.get("traceId"))
                .details(details)
                .build());
    }
}
