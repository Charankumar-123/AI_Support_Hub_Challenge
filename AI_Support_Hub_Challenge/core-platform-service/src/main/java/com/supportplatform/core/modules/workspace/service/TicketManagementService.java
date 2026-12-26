package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos;
import com.supportplatform.core.modules.workspace.repository.SlaPolicyRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCallbackRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AddTicketCommentRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.CreateTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.DuplicateTicketCandidateDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.LinkConversationRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.LinkTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.LinkedTicketItemDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketCommentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketDetailDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UpdateTicketRequestDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCategoryEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCommentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.entity.TicketLinkEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCategoryRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCommentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketLinkRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Core Ticket Lifecycle Service coordinating creation, category resolution, status transitions,
 * duplicate detection, ticket/conversation linking, and full history/audit hydration.
 */
@Service
@RequiredArgsConstructor
public class TicketManagementService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> VALID_STATUSES = Set.of(
            "NEW", "OPEN", "ASSIGNED", "IN_PROGRESS", "WAITING_FOR_CUSTOMER",
            "WAITING_FOR_APPROVAL", "WAITING_FOR_EXTERNAL_SYSTEM", "RESOLVED", "CLOSED");
    private static final Set<String> VALID_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Set<String> VALID_LINK_TYPES = Set.of("RELATED", "DUPLICATE_OF", "CAUSED_BY", "FOLLOW_UP_OF");

    private final TicketRepository ticketRepository;
    private final TicketCommentRepository commentRepository;
    private final TicketCategoryRepository categoryRepository;
    private final TicketLinkRepository linkRepository;
    private final CustomerRepository customerRepository;
    private final DepartmentRepository departmentRepository;
    private final TenantUserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository conversationMessageRepository;
    private final TicketCategoryService categoryService;
    private final TicketAssignmentService assignmentService;
    private final TicketHistoryService historyService;
    private final TicketAuditService auditService;
    private final TicketAttachmentService attachmentService;
    private final ConversationService conversationService;

    @Autowired(required = false)
    private CustomerPostCallNotificationService customerNotificationService;
    @Autowired(required = false)
    private TicketCallbackRequestRepository callbackRepository;
    @Autowired(required = false)
    private SlaPolicyRepository slaPolicyRepository;
    @Autowired(required = false)
    private AgentRoutingEngineService routingEngineService;

    @Transactional(readOnly = true)
    public PagedResponse<TicketSummaryDto> listTickets(
            AuthenticatedUserPrincipal principal,
            String queueFilter,
            String status,
            String priority,
            String categoryCode,
            String search,
            int page,
            int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        String qMode = queueFilter != null ? queueFilter.trim().toUpperCase() : "ALL";
        if (!qMode.equals("MINE") && !qMode.equals("UNASSIGNED")) qMode = "ALL";
        if (!hasElevatedQueueAccess(principal) && "ALL".equals(qMode)) {
            qMode = "MINE_OR_UNASSIGNED";
        }
        String st = normalizeFilter(status);
        String pr = normalizeFilter(priority);
        String cat = normalizeFilter(categoryCode);
        String q = (search != null && !search.isBlank()) ? "%" + search.trim().toLowerCase() + "%" : "";

        Page<TicketEntity> ticketPage = ticketRepository.searchTickets(
                qMode, principal != null ? principal.getUserId() : null, st, pr, cat, q, pageable);

        return PagedResponse.of(ticketPage, mapSummariesBatch(ticketPage.getContent()));
    }

    @Transactional(readOnly = true)
    public TicketDetailDto getTicketDetail(UUID ticketId) {
        return getTicketDetail(null, ticketId);
    }

    @Transactional(readOnly = true)
    public TicketDetailDto getTicketDetail(AuthenticatedUserPrincipal principal, UUID ticketId) {
        TicketEntity t = requireTicket(ticketId);
        assertTicketAccess(principal, t);
        return toDetailDto(t);
    }

    @Transactional
    public TicketDetailDto createTicket(AuthenticatedUserPrincipal principal, CreateTicketRequestDto req) {
        String channel = (req.getChannelType() != null && !req.getChannelType().isBlank())
                ? req.getChannelType().trim().toUpperCase() : "MANUAL";
        CustomerEntity customer = resolveOrCreateManualCustomer(req);
        UUID convId = resolveOrCreateConversation(req, customer, channel);

        TicketCategoryEntity category = categoryService.resolveCategory(
                req.getCategoryCode(), req.getSubject() + " " + safe(req.getInitialMessage()));
        String priority = resolvePriority(req.getPriority(), category);

        TicketEntity ticket = createAndRecordTicket(
                customer.getId(),
                convId,
                req.getDepartmentId(),
                category,
                channel,
                priority,
                req.getAssignedAgentId() != null ? "ASSIGNED" : "OPEN",
                req.getAssignedAgentId(),
                req.getSubject().trim(),
                principal,
                "Ticket created via " + channel);

        if (req.getInitialMessage() != null && !req.getInitialMessage().isBlank()) {
            conversationMessageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(convId)
                    .senderType("CUSTOMER")
                    .senderName(customer.getFullName())
                    .channelType(channel)
                    .content(req.getInitialMessage().trim())
                    .build());
        }
        return toDetailDto(ticket);
    }

    /**
     * Unified creation entry point for Voice, Chat, Email, and Escalation interactions.
     */
    @Transactional
    public TicketEntity createInteractionTicket(
            UUID customerId,
            UUID conversationId,
            String sourceChannel,
            String requestedPriority,
            String status,
            String subject,
            String requestedCategoryCode) {
        TicketCategoryEntity category = categoryService.resolveCategory(requestedCategoryCode, subject);
        String priority = resolvePriority(requestedPriority, category);
        String initialStatus = (status != null && VALID_STATUSES.contains(status.trim().toUpperCase()))
                ? status.trim().toUpperCase()
                : "OPEN";

        return createAndRecordTicket(
                customerId,
                conversationId,
                null,
                category,
                sourceChannel != null ? sourceChannel : "WEB_TEXT_CHAT",
                priority,
                initialStatus,
                null,
                subject,
                null,
                "Auto-created from " + (sourceChannel != null ? sourceChannel : "omnichannel") + " interaction");
    }

    @Transactional
    public TicketDetailDto claimTicket(AuthenticatedUserPrincipal principal, UUID ticketId, Long expectedVersion) {
        TicketEntity ticket = requireTicket(ticketId);
        if (ticket.getAssignedAgentId() != null && !ticket.getAssignedAgentId().equals(principal.getUserId())) {
            throw new ApiException("Ticket was already claimed by another agent.", HttpStatus.CONFLICT);
        }
        TicketEntity saved = assignmentService.assignTicket(
                principal, ticket, principal.getUserId(), expectedVersion, "Self-claimed from queue");
        return toDetailDto(saved);
    }

    @Transactional
    public TicketDetailDto assignTicket(
            AuthenticatedUserPrincipal principal, UUID ticketId, UUID agentId, Long expectedVersion, String reason) {
        TicketEntity ticket = requireTicket(ticketId);
        assertTicketAccess(principal, ticket);
        if (principal != null && !hasElevatedQueueAccess(principal) && !principal.getUserId().equals(agentId)) {
            throw new ApiException("Only supervisors, managers, or admins can assign tickets to other agents.", HttpStatus.FORBIDDEN);
        }
        TicketEntity saved = assignmentService.assignTicket(principal, ticket, agentId, expectedVersion, reason);
        return toDetailDto(saved);
    }

    @Transactional
    public TicketDetailDto updateTicket(
            AuthenticatedUserPrincipal principal, UUID ticketId, UpdateTicketRequestDto req) {
        TicketEntity ticket = requireTicket(ticketId);
        assertTicketAccess(principal, ticket);
        if (req.getExpectedVersion() != null && !req.getExpectedVersion().equals(ticket.getVersion())) {
            throw new ApiException("Ticket version conflict. Please refresh.", HttpStatus.CONFLICT);
        }

        if (req.getAssignedAgentId() != null && !req.getAssignedAgentId().equals(ticket.getAssignedAgentId())) {
            if (principal != null && !hasElevatedQueueAccess(principal) && !principal.getUserId().equals(req.getAssignedAgentId())) {
                throw new ApiException("Only supervisors, managers, or admins can reassign tickets to other agents.", HttpStatus.FORBIDDEN);
            }
            ticket = assignmentService.assignTicket(
                    principal, ticket, req.getAssignedAgentId(), req.getExpectedVersion(), req.getStatusReason());
        }

        if (req.getStatus() != null && !req.getStatus().isBlank()) {
            applyStatusChange(principal, ticket, req.getStatus().trim().toUpperCase(), req.getStatusReason());
        }
        if (req.getPriority() != null && !req.getPriority().isBlank()) {
            applyPriorityChange(principal, ticket, req.getPriority().trim().toUpperCase());
        }
        if (req.getCategoryCode() != null && !req.getCategoryCode().isBlank()) {
            applyCategoryChange(principal, ticket, req.getCategoryCode().trim());
        }
        if (req.getResolutionSummary() != null) {
            ticket.setResolutionSummary(req.getResolutionSummary().trim());
        }

        TicketEntity saved = ticketRepository.saveAndFlush(ticket);
        auditService.record(principal, "TICKET_UPDATED", saved.getTicketNumber(),
                "status=" + saved.getStatus() + ", priority=" + saved.getPriority()
                        + ", category=" + saved.getCategoryCode());
        return toDetailDto(saved);
    }

    @Transactional
    public TicketDetailDto addComment(
            AuthenticatedUserPrincipal principal, UUID ticketId, AddTicketCommentRequestDto req) {
        TicketEntity ticket = requireTicket(ticketId);
        assertTicketAccess(principal, ticket);
        boolean isInternal = Boolean.TRUE.equals(req.getIsInternal());
        String role = (principal.getRoles() != null && !principal.getRoles().isEmpty())
                ? principal.getRoles().get(0) : "SUPPORT_AGENT";

        commentRepository.save(TicketCommentEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .authorId(principal.getUserId().toString())
                .authorRole(role)
                .authorName(principal.getFullName())
                .body(req.getBody().trim())
                .isInternal(isInternal)
                .channelType(ticket.getSourceChannel())
                .build());

        Instant now = Instant.now();
        if (!isInternal) {
            if (ticket.getFirstRespondedAt() == null) {
                ticket.setFirstRespondedAt(now);
            }
            ticket.setAgentUnreadCustomerReply(false);
            ticket.setLastAgentReplyAt(now);
            ticket.setCustomerUnreadUpdates(
                    (ticket.getCustomerUnreadUpdates() != null ? ticket.getCustomerUnreadUpdates() : 0) + 1);
            if (Boolean.TRUE.equals(req.getRequestCustomerInfo())) {
                applyStatusChange(principal, ticket, "WAITING_FOR_CUSTOMER", "Agent requested follow-up info from customer");
            }
            if (ticket.getConversationId() != null) {
                conversationService.appendAgentReplyMessage(
                        ticket.getConversationId(),
                        principal.getUserId().toString(),
                        principal.getFullName(),
                        ticket.getSourceChannel(),
                        req.getBody().trim());
            }
            if (customerNotificationService != null) {
                String eventType = Boolean.TRUE.equals(req.getRequestCustomerInfo())
                        ? "WAITING_FOR_CUSTOMER"
                        : "AGENT_REPLY";
                customerNotificationService.notifyCustomerOnAgentUpdate(
                        resolveTenantKey(), ticket, principal.getFullName(), req.getBody().trim(), eventType);
            }
        }
        ticket.setUpdatedAt(now);
        ticketRepository.save(ticket);

        historyService.recordActivity(
                ticketId,
                "COMMENT_ADDED",
                principal,
                (isInternal ? "Added internal note" : "Sent public reply to customer"),
                "{\"isInternal\":" + isInternal + "}");
        auditService.record(principal, isInternal ? "TICKET_INTERNAL_NOTE" : "TICKET_PUBLIC_REPLY",
                ticket.getTicketNumber(), "Comment length=" + req.getBody().trim().length());
        return toDetailDto(ticket);
    }

    @Transactional
    public TicketDetailDto linkTickets(
            AuthenticatedUserPrincipal principal, UUID sourceTicketId, LinkTicketRequestDto req) {
        TicketEntity source = requireTicket(sourceTicketId);
        String linkType = req.getLinkType().trim().toUpperCase();
        if (!VALID_LINK_TYPES.contains(linkType)) {
            throw new ApiException("Invalid linkType: " + linkType, HttpStatus.BAD_REQUEST);
        }

        TicketEntity target = req.getTargetTicketId() != null
                ? requireTicket(req.getTargetTicketId())
                : ticketRepository.findByTicketNumberIgnoreCase(safe(req.getTargetTicketNumber()).trim())
                        .orElseThrow(() -> new ApiException("Target ticket not found.", HttpStatus.NOT_FOUND));

        if (source.getId().equals(target.getId())) {
            throw new ApiException("Cannot link a ticket to itself.", HttpStatus.BAD_REQUEST);
        }
        if (linkRepository.findBySourceTicketIdAndTargetTicketIdAndLinkType(
                source.getId(), target.getId(), linkType).isPresent()) {
            throw new ApiException("Tickets are already linked with type " + linkType, HttpStatus.CONFLICT);
        }

        linkRepository.save(TicketLinkEntity.builder()
                .id(UUID.randomUUID())
                .sourceTicketId(source.getId())
                .targetTicketId(target.getId())
                .linkType(linkType)
                .notes(req.getNotes() != null ? req.getNotes().trim() : null)
                .createdById(principal.getUserId().toString())
                .createdByName(principal.getFullName())
                .build());

        if ("DUPLICATE_OF".equals(linkType)) {
            source.setParentTicketId(target.getId());
            ticketRepository.save(source);
        }

        String desc = "Linked " + linkType + " -> " + target.getTicketNumber();
        historyService.recordActivity(source.getId(), "DUPLICATE_OF".equals(linkType) ? "DUPLICATE_FLAGGED" : "TICKET_LINKED",
                principal, desc, "{\"targetTicketNumber\":\"" + target.getTicketNumber() + "\"}");
        auditService.record(principal, "TICKET_LINKED", source.getTicketNumber(), desc);
        return toDetailDto(source);
    }

    @Transactional
    public TicketDetailDto linkConversation(
            AuthenticatedUserPrincipal principal, UUID ticketId, LinkConversationRequestDto req) {
        TicketEntity ticket = requireTicket(ticketId);
        conversationService.ensureLinked(ticket.getId(), req.getConversationId(), req.getLinkReason(), principal);
        auditService.record(principal, "CONVERSATION_LINKED_TO_TICKET", ticket.getTicketNumber(),
                "conversationId=" + req.getConversationId());
        return toDetailDto(ticket);
    }

    private TicketEntity createAndRecordTicket(
            UUID customerId,
            UUID conversationId,
            UUID requestedDeptId,
            TicketCategoryEntity category,
            String sourceChannel,
            String priority,
            String status,
            UUID assignedAgentId,
            String subject,
            AuthenticatedUserPrincipal actor,
            String reason) {
        UUID deptId = requestedDeptId != null ? requestedDeptId
                : departmentRepository.findFirstByOrderByIsDefaultDescCreatedAtAsc()
                        .map(DepartmentEntity::getId)
                        .orElseThrow(() -> new ApiException("No support department configured.", HttpStatus.BAD_REQUEST));

        String ticketNumber = "TKT-" + (10000 + SECURE_RANDOM.nextInt(89999));
        Instant now = Instant.now();

        TicketEntity ticket = ticketRepository.save(TicketEntity.builder()
                .id(UUID.randomUUID())
                .ticketNumber(ticketNumber)
                .customerId(customerId)
                .conversationId(conversationId)
                .departmentId(deptId)
                .categoryId(category != null ? category.getId() : null)
                .categoryCode(category != null ? category.getCode() : "GENERAL")
                .sourceChannel(sourceChannel)
                .assignedAgentId(assignedAgentId)
                .assignedAt(assignedAgentId != null ? now : null)
                .priority(priority)
                .status(status)
                .subject(subject.length() > 250 ? subject.substring(0, 250) : subject)
                .build());

        if (conversationId != null) {
            conversationService.ensureLinked(ticket.getId(), conversationId, "ORIGINATING_INTERACTION", null);
        }
        historyService.recordStatusTransition(ticket.getId(), null, status, actor, reason);
        historyService.recordActivity(ticket.getId(), "CREATED", actor,
                "Ticket " + ticketNumber + " created [" + ticket.getCategoryCode() + " / " + priority + "]",
                "{\"channel\":\"" + sourceChannel + "\",\"category\":\"" + ticket.getCategoryCode() + "\"}");
        auditService.record(actor, "TICKET_CREATED", ticketNumber,
                "category=" + ticket.getCategoryCode() + ", priority=" + priority + ", channel=" + sourceChannel);
        if (assignedAgentId == null && routingEngineService != null) {
            routingEngineService.autoRouteOnTicketCreation(ticket, actor);
            ticket = ticketRepository.findById(ticket.getId()).orElse(ticket);
        }
        return ticket;
    }

    private void applyStatusChange(AuthenticatedUserPrincipal principal, TicketEntity ticket, String next, String reason) {
        if (!VALID_STATUSES.contains(next)) {
            throw new ApiException("Invalid ticket status: " + next, HttpStatus.BAD_REQUEST);
        }
        String prev = ticket.getStatus();
        if (next.equalsIgnoreCase(prev)) {
            return;
        }
        Instant now = Instant.now();
        ticket.setStatus(next);
        if ("IN_PROGRESS".equals(next) && ticket.getFirstRespondedAt() == null) {
            ticket.setFirstRespondedAt(now);
        } else if ("RESOLVED".equals(next)) {
            ticket.setResolvedAt(now);
            ticket.setCustomerUnreadUpdates(
                    (ticket.getCustomerUnreadUpdates() != null ? ticket.getCustomerUnreadUpdates() : 0) + 1);
            if (customerNotificationService != null) {
                customerNotificationService.notifyCustomerOnAgentUpdate(
                        resolveTenantKey(),
                        ticket,
                        principal != null ? principal.getFullName() : "Support Specialist",
                        ticket.getResolutionSummary() != null && !ticket.getResolutionSummary().isBlank()
                                ? ticket.getResolutionSummary()
                                : "Your issue has been marked resolved. Please confirm or reopen if needed.",
                        "RESOLVED");
            }
        } else if ("CLOSED".equals(next)) {
            if (ticket.getResolvedAt() == null) ticket.setResolvedAt(now);
            ticket.setClosedAt(now);
        }
        historyService.recordStatusTransition(ticket.getId(), prev, next, principal, reason);
        historyService.recordActivity(ticket.getId(), "STATUS_CHANGED", principal,
                "Status changed from " + prev + " -> " + next + (reason != null && !reason.isBlank() ? " (" + reason + ")" : ""),
                "{\"from\":\"" + prev + "\",\"to\":\"" + next + "\"}");
    }

    private void applyPriorityChange(AuthenticatedUserPrincipal principal, TicketEntity ticket, String nextP) {
        if (!VALID_PRIORITIES.contains(nextP)) {
            throw new ApiException("Invalid ticket priority: " + nextP, HttpStatus.BAD_REQUEST);
        }
        String prev = ticket.getPriority();
        if (nextP.equalsIgnoreCase(prev)) {
            return;
        }
        ticket.setPriority(nextP);
        historyService.recordActivity(ticket.getId(), "PRIORITY_CHANGED", principal,
                "Priority changed from " + prev + " -> " + nextP, null);
    }

    private void applyCategoryChange(AuthenticatedUserPrincipal principal, TicketEntity ticket, String requestedCode) {
        TicketCategoryEntity cat = categoryRepository.findByCodeIgnoreCase(requestedCode)
                .orElseThrow(() -> new ApiException("Unknown ticket category: " + requestedCode, HttpStatus.BAD_REQUEST));
        String prev = ticket.getCategoryCode();
        if (cat.getCode().equalsIgnoreCase(prev)) {
            return;
        }
        ticket.setCategoryId(cat.getId());
        ticket.setCategoryCode(cat.getCode());
        historyService.recordActivity(ticket.getId(), "CATEGORY_CHANGED", principal,
                "Category changed from " + prev + " -> " + cat.getCode(), null);
    }

    private List<TicketSummaryDto> mapSummariesBatch(List<TicketEntity> tickets) {
        if (tickets.isEmpty()) return List.of();
        Set<UUID> custIds = tickets.stream().map(TicketEntity::getCustomerId).collect(Collectors.toSet());
        Set<UUID> deptIds = tickets.stream().map(TicketEntity::getDepartmentId).collect(Collectors.toSet());
        Set<UUID> agentIds = tickets.stream().map(TicketEntity::getAssignedAgentId)
                .filter(id -> id != null).collect(Collectors.toSet());
        Set<UUID> convIds = tickets.stream().map(TicketEntity::getConversationId)
                .filter(id -> id != null).collect(Collectors.toSet());

        Map<UUID, CustomerEntity> customers = customerRepository.findAllById(custIds).stream()
                .collect(Collectors.toMap(CustomerEntity::getId, c -> c));
        Map<UUID, DepartmentEntity> depts = departmentRepository.findAllById(deptIds).stream()
                .collect(Collectors.toMap(DepartmentEntity::getId, d -> d));
        Map<UUID, TenantUserEntity> agents = agentIds.isEmpty() ? Map.of()
                : userRepository.findAllById(agentIds).stream().collect(Collectors.toMap(TenantUserEntity::getId, u -> u));
        Map<UUID, ConversationEntity> convs = convIds.isEmpty() ? Map.of()
                : conversationRepository.findAllById(convIds).stream().collect(Collectors.toMap(ConversationEntity::getId, c -> c));
        Map<String, String> catNames = categoryRepository.findAll().stream()
                .collect(Collectors.toMap(TicketCategoryEntity::getCode, TicketCategoryEntity::getName, (a, b) -> a));

        return tickets.stream().map(t -> {
            CustomerEntity c = customers.get(t.getCustomerId());
            DepartmentEntity d = depts.get(t.getDepartmentId());
            TenantUserEntity agent = t.getAssignedAgentId() != null ? agents.get(t.getAssignedAgentId()) : null;
            ConversationEntity conv = t.getConversationId() != null ? convs.get(t.getConversationId()) : null;
            String handle = c == null ? "—" : (c.getPrimaryPhone() != null ? c.getPrimaryPhone()
                    : (c.getPrimaryEmail() != null ? c.getPrimaryEmail() : c.getInternalCode()));
            String catCode = t.getCategoryCode() != null ? t.getCategoryCode() : "GENERAL";

            return TicketSummaryDto.builder()
                    .id(t.getId())
                    .ticketNumber(t.getTicketNumber())
                    .subject(t.getSubject())
                    .status(t.getStatus())
                    .priority(t.getPriority())
                    .channelType(conv != null ? conv.getChannelType() : safe(t.getSourceChannel(), "WEB_TEXT_CHAT"))
                    .sourceChannel(safe(t.getSourceChannel(), "WEB_TEXT_CHAT"))
                    .categoryCode(catCode)
                    .categoryName(catNames.getOrDefault(catCode, catCode))
                    .customerName(c != null ? c.getFullName() : "Customer")
                    .customerHandle(handle)
                    .departmentName(d != null ? d.getName() : "Support")
                    .assignedAgentId(t.getAssignedAgentId())
                    .assignedAgentName(agent != null ? agent.getFullName() : null)
                    .version(t.getVersion())
                    .agentUnreadCustomerReply(Boolean.TRUE.equals(t.getAgentUnreadCustomerReply()))
                    .customerUnreadUpdates(t.getCustomerUnreadUpdates() != null ? t.getCustomerUnreadUpdates() : 0)
                    .csatRating(t.getCsatRating())
                    .slaDueAtUtc(toIso(t.getSlaDueAt()))
                    .createdAtUtc(toIso(t.getCreatedAt()))
                    .updatedAtUtc(toIso(t.getUpdatedAt()))
                    .assignedAtUtc(toIso(t.getAssignedAt()))
                    .resolvedAtUtc(toIso(t.getResolvedAt()))
                    .closedAtUtc(toIso(t.getClosedAt()))
                    .build();
        }).toList();
    }

    private TicketDetailDto toDetailDto(TicketEntity t) {
        CustomerEntity c = customerRepository.findById(t.getCustomerId()).orElse(null);
        DepartmentEntity d = departmentRepository.findById(t.getDepartmentId()).orElse(null);
        TenantUserEntity agent = t.getAssignedAgentId() != null ? userRepository.findById(t.getAssignedAgentId()).orElse(null) : null;
        ConversationEntity conv = t.getConversationId() != null ? conversationRepository.findById(t.getConversationId()).orElse(null) : null;
        String catCode = safe(t.getCategoryCode(), "GENERAL");
        String catName = categoryRepository.findByCodeIgnoreCase(catCode).map(TicketCategoryEntity::getName).orElse(catCode);

        List<TicketCommentDto> comments = commentRepository.findByTicketIdOrderByCreatedAtAsc(t.getId()).stream()
                .map(cm -> TicketCommentDto.builder()
                        .id(cm.getId())
                        .authorName(cm.getAuthorName())
                        .authorRole(cm.getAuthorRole())
                        .body(cm.getBody())
                        .isInternal(cm.getIsInternal())
                        .channelType(cm.getChannelType())
                        .createdAtUtc(toIso(cm.getCreatedAt()))
                        .build())
                .toList();

        return TicketDetailDto.builder()
                .id(t.getId())
                .ticketNumber(t.getTicketNumber())
                .subject(t.getSubject())
                .status(t.getStatus())
                .priority(t.getPriority())
                .channelType(conv != null ? conv.getChannelType() : safe(t.getSourceChannel(), "WEB_TEXT_CHAT"))
                .sourceChannel(safe(t.getSourceChannel(), "WEB_TEXT_CHAT"))
                .categoryId(t.getCategoryId())
                .categoryCode(catCode)
                .categoryName(catName)
                .parentTicketId(t.getParentTicketId())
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
                .agentUnreadCustomerReply(Boolean.TRUE.equals(t.getAgentUnreadCustomerReply()))
                .customerUnreadUpdates(t.getCustomerUnreadUpdates() != null ? t.getCustomerUnreadUpdates() : 0)
                .csatRating(t.getCsatRating())
                .csatFeedback(t.getCsatFeedback())
                .slaDueAtUtc(computeSlaDueIso(t))
                .callbacks(loadCallbacks(t.getId()))
                .notifications(customerNotificationService != null
                        ? customerNotificationService.listNotifications(t.getId())
                        : List.of())
                .comments(comments)
                .conversationMessages(conversationService.listMergedMessages(t.getId(), t.getConversationId()))
                .activities(historyService.listActivities(t.getId()))
                .statusHistory(historyService.listStatusHistory(t.getId()))
                .attachments(attachmentService.listAttachments(t.getId()))
                .linkedTickets(loadLinkedTickets(t.getId()))
                .linkedConversations(conversationService.listLinkedConversations(t.getId(), t.getConversationId()))
                .duplicateCandidates(detectDuplicates(t))
                .createdAtUtc(toIso(t.getCreatedAt()))
                .updatedAtUtc(toIso(t.getUpdatedAt()))
                .assignedAtUtc(toIso(t.getAssignedAt()))
                .firstRespondedAtUtc(toIso(t.getFirstRespondedAt()))
                .resolvedAtUtc(toIso(t.getResolvedAt()))
                .closedAtUtc(toIso(t.getClosedAt()))
                .build();
    }

    private String resolveTenantKey() {
        String schema = TenantContextHolder.getTenantSchemaOrDefault();
        return schema != null ? schema.replaceFirst("^tenant_", "") : "support";
    }

    private String computeSlaDueIso(TicketEntity t) {
        if (t.getSlaDueAt() != null) {
            return t.getSlaDueAt().toString();
        }
        if (t.getCreatedAt() == null) {
            return null;
        }
        int mins = slaPolicyRepository != null
                ? slaPolicyRepository.findByPriorityIgnoreCase(t.getPriority() != null ? t.getPriority() : "MEDIUM")
                        .map(s -> s.getResolutionMinutes())
                        .orElse(240)
                : 240;
        return t.getCreatedAt().plus(mins, java.time.temporal.ChronoUnit.MINUTES).toString();
    }

    private List<CustomerPostCallDtos.CallbackRequestDto> loadCallbacks(UUID ticketId) {
        if (callbackRepository == null) {
            return List.of();
        }
        return callbackRepository.findByTicketIdOrderByCreatedAtDesc(ticketId).stream()
                .map(cb -> CustomerPostCallDtos.CallbackRequestDto.builder()
                        .id(cb.getId())
                        .callbackPhone(cb.getCallbackPhone())
                        .preferredWindow(cb.getPreferredWindow())
                        .notes(cb.getNotes())
                        .status(cb.getStatus())
                        .createdAtUtc(toIso(cb.getCreatedAt()))
                        .build())
                .toList();
    }

    private List<LinkedTicketItemDto> loadLinkedTickets(UUID ticketId) {
        List<TicketLinkEntity> links = linkRepository.findBySourceTicketIdOrTargetTicketIdOrderByCreatedAtDesc(ticketId, ticketId);
        if (links.isEmpty()) return List.of();
        Set<UUID> otherIds = new LinkedHashSet<>();
        for (TicketLinkEntity l : links) {
            otherIds.add(l.getSourceTicketId().equals(ticketId) ? l.getTargetTicketId() : l.getSourceTicketId());
        }
        Map<UUID, TicketEntity> byId = ticketRepository.findByIdIn(otherIds).stream()
                .collect(Collectors.toMap(TicketEntity::getId, x -> x));

        return links.stream().map(l -> {
            boolean isOutgoing = l.getSourceTicketId().equals(ticketId);
            TicketEntity other = byId.get(isOutgoing ? l.getTargetTicketId() : l.getSourceTicketId());
            if (other == null) return null;
            return LinkedTicketItemDto.builder()
                    .linkId(l.getId())
                    .ticketId(other.getId())
                    .ticketNumber(other.getTicketNumber())
                    .subject(other.getSubject())
                    .status(other.getStatus())
                    .priority(other.getPriority())
                    .linkType(l.getLinkType())
                    .direction(isOutgoing ? "OUTGOING" : "INCOMING")
                    .notes(l.getNotes())
                    .createdAtUtc(toIso(l.getCreatedAt()))
                    .build();
        }).filter(item -> item != null).toList();
    }

    private List<DuplicateTicketCandidateDto> detectDuplicates(TicketEntity current) {
        List<TicketEntity> sameCustomer = ticketRepository
                .findByCustomerIdOrderByCreatedAtDesc(current.getCustomerId(), PageRequest.of(0, 15))
                .getContent();
        Set<String> baseTokens = tokenize(current.getSubject());
        if (baseTokens.isEmpty()) return List.of();

        return sameCustomer.stream()
                .filter(other -> !other.getId().equals(current.getId()))
                .map(other -> {
                    int score = similarityPercent(baseTokens, tokenize(other.getSubject()),
                            safe(current.getCategoryCode()), safe(other.getCategoryCode()));
                    return score >= 35 ? DuplicateTicketCandidateDto.builder()
                            .ticketId(other.getId())
                            .ticketNumber(other.getTicketNumber())
                            .subject(other.getSubject())
                            .status(other.getStatus())
                            .priority(other.getPriority())
                            .similarityScore(score)
                            .createdAtUtc(toIso(other.getCreatedAt()))
                            .build() : null;
                })
                .filter(c -> c != null)
                .sorted((a, b) -> Integer.compare(b.getSimilarityScore(), a.getSimilarityScore()))
                .limit(5)
                .toList();
    }

    private int similarityPercent(Set<String> a, Set<String> b, String catA, String catB) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        Set<String> inter = new HashSet<>(a);
        inter.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        int jaccard = (int) Math.round((inter.size() * 100.0) / union.size());
        if (!catA.isEmpty() && catA.equalsIgnoreCase(catB)) {
            jaccard = Math.min(100, jaccard + 15);
        }
        return jaccard;
    }

    private Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) return Set.of();
        return Arrays.stream(text.toLowerCase().replaceAll("[^\\p{L}\\p{N}\\s]", " ").split("\\s+"))
                .filter(w -> w.length() >= 3)
                .collect(Collectors.toSet());
    }

    private CustomerEntity resolveOrCreateManualCustomer(CreateTicketRequestDto req) {
        return customerRepository.save(CustomerEntity.builder()
                .id(UUID.randomUUID())
                .internalCode("CUS-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase())
                .fullName(req.getCustomerName().trim())
                .primaryPhone(req.getCustomerPhone())
                .primaryEmail(req.getCustomerEmail())
                .verificationStatus("SESSION_VERIFIED")
                .build());
    }

    private UUID resolveOrCreateConversation(CreateTicketRequestDto req, CustomerEntity customer, String channel) {
        if (req.getConversationId() != null && conversationRepository.findById(req.getConversationId()).isPresent()) {
            return req.getConversationId();
        }
        return conversationRepository.save(ConversationEntity.builder()
                .id(UUID.randomUUID())
                .customerId(customer.getId())
                .channelType(channel)
                .status("OPEN")
                .aiHandled(false)
                .summary(req.getSubject().trim())
                .build()).getId();
    }

    private String resolvePriority(String requested, TicketCategoryEntity category) {
        if (requested != null && VALID_PRIORITIES.contains(requested.trim().toUpperCase())) {
            return requested.trim().toUpperCase();
        }
        if (category != null && category.getDefaultPriority() != null
                && VALID_PRIORITIES.contains(category.getDefaultPriority().toUpperCase())) {
            return category.getDefaultPriority().toUpperCase();
        }
        return "MEDIUM";
    }

    private TicketEntity requireTicket(UUID ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));
    }

    public boolean hasElevatedQueueAccess(AuthenticatedUserPrincipal principal) {
        if (principal == null) {
            return true;
        }
        if (principal.getRoles() != null) {
            for (String r : principal.getRoles()) {
                String clean = r.startsWith("ROLE_") ? r.substring(5) : r;
                if ("ORG_ADMIN".equalsIgnoreCase(clean)
                        || "SUPPORT_MANAGER".equalsIgnoreCase(clean)
                        || "SUPERVISOR".equalsIgnoreCase(clean)
                        || "AI_CONFIG_ADMIN".equalsIgnoreCase(clean)) {
                    return true;
                }
            }
        }
        if (principal.getFunctionalities() != null) {
            for (String f : principal.getFunctionalities()) {
                String clean = f.startsWith("FUNC_") ? f.substring(5) : f;
                if ("TEAM_QUEUE_MONITOR".equalsIgnoreCase(clean)
                        || "TICKET_REASSIGN".equalsIgnoreCase(clean)) {
                    return true;
                }
            }
        }
        return false;
    }

    public void assertTicketAccess(AuthenticatedUserPrincipal principal, TicketEntity ticket) {
        if (principal == null || hasElevatedQueueAccess(principal)) {
            return;
        }
        if (ticket.getAssignedAgentId() != null && !ticket.getAssignedAgentId().equals(principal.getUserId())) {
            throw new ApiException(
                    "Access denied: this ticket is assigned to another support agent.",
                    HttpStatus.FORBIDDEN);
        }
    }

    @Transactional(readOnly = true)
    public boolean canAgentAccessCustomer(AuthenticatedUserPrincipal principal, UUID customerId) {
        if (principal == null || hasElevatedQueueAccess(principal)) {
            return true;
        }
        if (!ticketRepository.existsByCustomerId(customerId)) {
            return true;
        }
        return ticketRepository.existsAccessibleTicketForAgent(customerId, principal.getUserId());
    }

    private String normalizeFilter(String raw) {
        return (raw != null && !raw.isBlank() && !"ALL".equalsIgnoreCase(raw)) ? raw.trim().toUpperCase() : "";
    }

    private String safe(String v) {
        return v == null ? "" : v;
    }

    private String safe(String v, String fallback) {
        return (v != null && !v.isBlank()) ? v : fallback;
    }

    private String toIso(Instant instant) {
        return instant != null ? instant.toString() : null;
    }
}
