package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.entity.TicketCommentEntity;
import com.supportplatform.core.modules.workspace.repository.TicketCommentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentTransferHistoryDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.ConversationOwnershipDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.PublicConversationPollDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.PublicMessageDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TakeoverQueueItemDto;
import com.supportplatform.core.modules.workspace.entity.AgentTransferHistoryEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationOwnershipEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.AgentTransferHistoryRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationOwnershipRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Atomic conversation ownership state machine:
 * AI_ACTIVE -> HUMAN_REQUESTED -> HUMAN_ACTIVE -> AI_ACTIVE -> COMPLETED
 * Ensures AI and human agents never respond concurrently on the same conversation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConversationOwnershipService {

    public static final String STATE_AI_ACTIVE = "AI_ACTIVE";
    public static final String STATE_HUMAN_REQUESTED = "HUMAN_REQUESTED";
    public static final String STATE_HUMAN_ACTIVE = "HUMAN_ACTIVE";
    public static final String STATE_COMPLETED = "COMPLETED";

    private static final Set<String> QUEUE_STATES = Set.of(STATE_HUMAN_REQUESTED, STATE_HUMAN_ACTIVE);

    private final ConversationRepository conversationRepository;
    private final ConversationOwnershipRepository ownershipRepository;
    private final ConversationMessageRepository messageRepository;
    private final AgentTransferHistoryRepository transferHistoryRepository;
    private final AgentWorkloadRepository workloadRepository;
    private final TicketRepository ticketRepository;
    private final CustomerRepository customerRepository;
    private final TenantUserRepository userRepository;
    private final AgentProfileAndPresenceService agentService;
    private final AgentRoutingEngineService routingEngineService;
    private final TicketHistoryService historyService;
    private final TicketAuditService auditService;
    private final VoiceHandoffBridgeClient voiceHandoffBridge;

    @Autowired(required = false)
    private TicketCommentRepository ticketCommentRepository;
    @Autowired(required = false)
    private CustomerPostCallNotificationService customerNotificationService;
    @Autowired(required = false)
    private org.springframework.messaging.simp.SimpMessagingTemplate stompMessagingTemplate;

    @Transactional
    public ConversationOwnershipDto getOrInitializeOwnership(UUID conversationId) {
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conversation);
        return toOwnershipDto(ownership, 0);
    }

    /**
     * Checks whether AI is allowed to generate customer-facing responses for this conversation.
     * Any state other than AI_ACTIVE suppresses AI output to prevent AI and human speaking together.
     */
    @Transactional(readOnly = true)
    public boolean isAiResponseAllowed(UUID conversationId) {
        Optional<ConversationOwnershipEntity> ownership = ownershipRepository.findByConversationId(conversationId);
        if (ownership.isPresent()) {
            return STATE_AI_ACTIVE.equalsIgnoreCase(ownership.get().getOwnershipState());
        }
        return conversationRepository.findById(conversationId)
                .map(c -> Boolean.TRUE.equals(c.getAiHandled())
                        && (c.getOwnershipState() == null || STATE_AI_ACTIVE.equalsIgnoreCase(c.getOwnershipState())))
                .orElse(true);
    }

    @Transactional
    public ConversationOwnershipDto requestHumanHandoff(
            UUID conversationId,
            String reason,
            String suppliedSummary,
            String categoryHint,
            String priorityHint,
            AuthenticatedUserPrincipal actor) {
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conversation);

        if (STATE_HUMAN_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())) {
            return toOwnershipDto(ownership, 0);
        }
        if (STATE_COMPLETED.equalsIgnoreCase(ownership.getOwnershipState())) {
            throw new ApiException("Cannot request human handoff on a completed conversation.", HttpStatus.BAD_REQUEST);
        }

        List<AgentRosterItemDto> roster = agentService.listAgentRoster();
        long queuedCount = ownershipRepository.countByOwnershipState(STATE_HUMAN_REQUESTED);
        int estimatedWaitMinutes = routingEngineService.estimateWaitMinutes(roster, queuedCount);
        Optional<AgentRoutingEngineService.RoutingCandidate> recommended =
                routingEngineService.selectBestCandidateForConversation(roster, categoryHint, priorityHint, null);

        Instant now = Instant.now();
        String summary = (suppliedSummary != null && !suppliedSummary.isBlank())
                ? suppliedSummary.trim()
                : buildConversationSummary(conversationId);

        if (STATE_AI_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())) {
            int updated = ownershipRepository.atomicRequestHuman(
                    conversationId,
                    ownership.getVersion(),
                    reason != null && !reason.isBlank() ? reason.trim() : "Customer requested human specialist",
                    summary,
                    now);
            if (updated == 0) {
                throw new ApiException("Conversation ownership changed concurrently; please refresh.", HttpStatus.CONFLICT);
            }
            ownership = ownershipRepository.findByConversationId(conversationId).orElseThrow();
            transferHistoryRepository.save(AgentTransferHistoryEntity.builder()
                    .conversationId(conversationId)
                    .fromOwnerType("AI")
                    .toOwnerType("HUMAN")
                    .toAgentId(recommended.map(c -> c.agent().getUserId()).orElse(null))
                    .transferType("ESCALATION")
                    .reason(reason != null ? reason : "Customer requested human support")
                    .actorUserId(actor != null ? actor.getUserId() : null)
                    .build());
        } else {
            ownership.setAiSummary(summary);
            ownershipRepository.save(ownership);
        }

        conversation.setOwnershipState(STATE_HUMAN_REQUESTED);
        conversation.setStatus("ESCALATED");
        conversation.setResolutionType("ESCALATED_HUMAN");
        conversation.setAiHandled(false);
        if (conversation.getQueuedForHumanAt() == null) {
            conversation.setQueuedForHumanAt(now);
        }
        if (recommended.isPresent() && conversation.getAssignedAgentId() == null) {
            conversation.setAssignedAgentId(recommended.get().agent().getUserId());
        }
        conversation.setSummary(summary);
        conversationRepository.save(conversation);

        voiceHandoffBridge.notifyOwnershipChange(
                conversationId,
                STATE_HUMAN_REQUESTED,
                recommended.map(c -> c.agent().getFullName()).orElse(null),
                null);

        auditService.record(
                actor,
                "CONVERSATION_HUMAN_REQUESTED",
                "conversation:" + conversationId,
                "estimatedWaitMin=" + estimatedWaitMinutes);

        ConversationOwnershipDto dto = toOwnershipDto(ownership, recommended.isPresent() ? 1 : estimatedWaitMinutes);
        publishWidgetOwnershipEvent(conversationId, dto);
        return dto;
    }

    @Transactional
    public ConversationOwnershipDto requestHumanByCustomerHandle(
            UUID conversationId,
            String customerHandle,
            String reason) {
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        CustomerEntity customer = customerRepository.findById(conversation.getCustomerId())
                .orElseThrow(() -> new ApiException("Customer not found.", HttpStatus.NOT_FOUND));
        if (!matchesCustomerHandle(customer, customerHandle)) {
            throw new ApiException("Access denied for conversation handle.", HttpStatus.FORBIDDEN);
        }
        ConversationOwnershipDto result = requestHumanHandoff(
                conversationId, reason, null, "GENERAL", "HIGH", null);
        String waitNotice = result.getEstimatedWaitMinutes() <= 1
                ? "Certainly. Connecting you to a human specialist now — please wait a moment."
                : "Certainly. All specialists are assisting other customers right now. Estimated wait time is ~"
                        + result.getEstimatedWaitMinutes()
                        + " minutes. We've queued you with priority and will respond shortly or follow up via callback.";
        saveSystemMessage(conversation, waitNotice);
        return result;
    }

    @Transactional
    public ConversationOwnershipDto acceptTakeover(
            UUID conversationId,
            AuthenticatedUserPrincipal actor,
            String note) {
        if (actor == null || actor.getUserId() == null) {
            throw new ApiException("Authenticated support agent required.", HttpStatus.UNAUTHORIZED);
        }
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conversation);

        if (STATE_COMPLETED.equalsIgnoreCase(ownership.getOwnershipState())) {
            throw new ApiException("Cannot take over a completed conversation.", HttpStatus.BAD_REQUEST);
        }
        if (STATE_HUMAN_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())) {
            if (actor.getUserId().equals(ownership.getActiveAgentId())) {
                return toOwnershipDto(ownership, 0);
            }
            throw new ApiException(
                    "Conversation has already been accepted by another human agent. Use Transfer instead.",
                    HttpStatus.CONFLICT);
        }

        AgentRosterItemDto agent = agentService.getAgentRosterItem(actor.getUserId());
        Instant now = Instant.now();
        int acquired = workloadRepository.incrementConversationLoadIfUnderLimit(
                agent.getUserId(), agent.getMaxConcurrentConversations(), now);
        if (acquired == 0) {
            throw new ApiException(
                    "Maximum concurrent active conversations reached (" + agent.getMaxConcurrentConversations() + ").",
                    HttpStatus.CONFLICT);
        }

        long waitSeconds = ownership.getQueuedAt() != null && !now.isBefore(ownership.getQueuedAt())
                ? Duration.between(ownership.getQueuedAt(), now).getSeconds()
                : 0L;
        String summary = ownership.getAiSummary() != null && !ownership.getAiSummary().isBlank()
                ? ownership.getAiSummary()
                : buildConversationSummary(conversationId);

        int updated = ownershipRepository.atomicTakeOver(
                conversationId,
                ownership.getVersion(),
                agent.getUserId(),
                waitSeconds,
                summary,
                now);
        if (updated == 0) {
            workloadRepository.decrementConversationLoad(agent.getUserId(), now);
            throw new ApiException(
                    "Conversation was accepted concurrently by another agent.",
                    HttpStatus.CONFLICT);
        }

        String prevState = ownership.getOwnershipState();
        ownership = ownershipRepository.findByConversationId(conversationId).orElseThrow();

        conversation.setOwnershipState(STATE_HUMAN_ACTIVE);
        conversation.setAiHandled(false);
        conversation.setAssignedAgentId(agent.getUserId());
        conversation.setStatus("ACTIVE");
        conversation.setSummary(summary);
        conversationRepository.save(conversation);

        // Record transparent takeover event for customer and audit timeline
        saveSystemMessage(
                conversation,
                agent.getFullName() + " has joined the conversation and taken over from the AI assistant.");

        transferHistoryRepository.save(AgentTransferHistoryEntity.builder()
                .conversationId(conversationId)
                .fromOwnerType("AI")
                .toOwnerType("HUMAN")
                .toAgentId(agent.getUserId())
                .transferType("TAKEOVER")
                .reason(note != null && !note.isBlank()
                        ? note.trim()
                        : "Accepted from " + prevState + " by " + agent.getFullName())
                .actorUserId(agent.getUserId())
                .build());

        syncLinkedTicketOnTakeover(conversationId, agent, actor);

        voiceHandoffBridge.notifyOwnershipChange(
                conversationId,
                STATE_HUMAN_ACTIVE,
                agent.getFullName(),
                agent.getFullName() + " from our support team has joined your call and is ready to help.");

        auditService.record(
                actor,
                "CONVERSATION_TAKEOVER_ACCEPTED",
                "conversation:" + conversationId,
                "agent=" + agent.getEmail());

        ConversationOwnershipDto dto = toOwnershipDto(ownership, 0);
        publishWidgetOwnershipEvent(conversationId, dto);
        return dto;
    }

    @Transactional
    public PublicMessageDto sendAgentReply(
            UUID conversationId,
            AuthenticatedUserPrincipal actor,
            String content,
            boolean speakVoice) {
        if (actor == null || actor.getUserId() == null) {
            throw new ApiException("Authenticated support agent required.", HttpStatus.UNAUTHORIZED);
        }
        if (content == null || content.isBlank()) {
            throw new ApiException("Reply message content cannot be blank.", HttpStatus.BAD_REQUEST);
        }

        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conversation);

        boolean isCompletedPostCall = STATE_COMPLETED.equalsIgnoreCase(ownership.getOwnershipState());
        var linkedTicketOpt = ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(conversationId);
        if (!STATE_HUMAN_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())
                && !(isCompletedPostCall && linkedTicketOpt.isPresent())) {
            throw new ApiException(
                    "Conversation must be in HUMAN_ACTIVE state (click Accept Takeover first). Current state: "
                            + ownership.getOwnershipState(),
                    HttpStatus.CONFLICT);
        }
        if (STATE_HUMAN_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())
                && ownership.getActiveAgentId() != null
                && !ownership.getActiveAgentId().equals(actor.getUserId())
                && !isSupervisorOrManager(actor)) {
            throw new ApiException("This conversation is actively owned by another agent.", HttpStatus.FORBIDDEN);
        }

        ConversationMessageEntity saved = messageRepository.save(ConversationMessageEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(conversationId)
                .senderType("AGENT")
                .senderId(actor.getUserId().toString())
                .senderName(actor.getFullName() != null ? actor.getFullName() : "Support Specialist")
                .channelType(conversation.getChannelType())
                .content(content.trim())
                .build());

        Instant now = Instant.now();
        conversation.setUpdatedAt(now);
        conversationRepository.save(conversation);

        linkedTicketOpt.ifPresent(ticket -> {
            if (ticket.getFirstRespondedAt() == null) {
                ticket.setFirstRespondedAt(now);
            }
            if ("ASSIGNED".equalsIgnoreCase(ticket.getStatus()) || "OPEN".equalsIgnoreCase(ticket.getStatus())) {
                String oldStatus = ticket.getStatus();
                ticket.setStatus(isCompletedPostCall ? "WAITING_FOR_CUSTOMER" : "IN_PROGRESS");
                historyService.recordStatusTransition(
                        ticket.getId(), oldStatus, ticket.getStatus(), actor, "Human agent replied to customer");
            } else if (isCompletedPostCall) {
                String oldStatus = ticket.getStatus();
                ticket.setStatus("WAITING_FOR_CUSTOMER");
                historyService.recordStatusTransition(
                        ticket.getId(), oldStatus, "WAITING_FOR_CUSTOMER", actor, "Post-call follow-up sent to customer");
            }
            ticket.setAgentUnreadCustomerReply(false);
            ticket.setLastAgentReplyAt(now);
            ticket.setCustomerUnreadUpdates(
                    (ticket.getCustomerUnreadUpdates() != null ? ticket.getCustomerUnreadUpdates() : 0) + 1);
            ticketRepository.save(ticket);

            boolean notifyExternalChannel = isCompletedPostCall
                    || "EMAIL".equalsIgnoreCase(conversation.getChannelType())
                    || "WHATSAPP".equalsIgnoreCase(conversation.getChannelType());
            if (notifyExternalChannel && ticketCommentRepository != null) {
                ticketCommentRepository.save(TicketCommentEntity.builder()
                        .id(UUID.randomUUID())
                        .ticketId(ticket.getId())
                        .authorId(actor.getUserId().toString())
                        .authorRole("SUPPORT_AGENT")
                        .authorName(saved.getSenderName())
                        .body(saved.getContent())
                        .isInternal(false)
                        .channelType("EMAIL".equalsIgnoreCase(conversation.getChannelType())
                                ? "EMAIL" : "WEB_TICKET_PORTAL")
                        .build());
            }
            if (notifyExternalChannel && customerNotificationService != null) {
                String schema = TenantContextHolder.getTenantSchemaOrDefault();
                String tenantKey = schema != null ? schema.replaceFirst("^tenant_", "") : "support";
                customerNotificationService.notifyCustomerOnAgentUpdate(
                        tenantKey, ticket, saved.getSenderName(), saved.getContent(), "WAITING_FOR_CUSTOMER");
            }
            historyService.recordActivity(
                    ticket.getId(), "AGENT_REPLY", actor,
                    isCompletedPostCall ? "Sent post-call follow-up to customer ticket portal" : "Agent replied during live takeover",
                    null);
        });

        boolean isVoiceChannel = !isCompletedPostCall && (speakVoice
                || "VOICE_CALL".equalsIgnoreCase(conversation.getChannelType())
                || "WEBPAGE_VOICE".equalsIgnoreCase(conversation.getChannelType()));
        if (isVoiceChannel) {
            voiceHandoffBridge.sendAgentSpokenReply(
                    conversationId,
                    saved.getSenderName(),
                    saved.getContent(),
                    true);
        }

        publishWidgetMessageEvent(saved);

        return PublicMessageDto.builder()
                .id(saved.getId())
                .senderType(saved.getSenderType())
                .senderName(saved.getSenderName())
                .content(saved.getContent())
                .createdAt(saved.getCreatedAt())
                .build();
    }

    @Transactional
    public ConversationOwnershipDto transferConversation(
            UUID conversationId,
            UUID targetAgentId,
            String reason,
            AuthenticatedUserPrincipal actor) {
        if (targetAgentId == null) {
            throw new ApiException("targetAgentId is required.", HttpStatus.BAD_REQUEST);
        }
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conversation);

        boolean isRequestedSupervisorAssign = STATE_HUMAN_REQUESTED.equalsIgnoreCase(ownership.getOwnershipState())
                && isSupervisorOrManager(actor);
        if (!STATE_HUMAN_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState()) && !isRequestedSupervisorAssign) {
            throw new ApiException(
                    "Only HUMAN_ACTIVE conversations (or HUMAN_REQUESTED by supervisor) can be assigned or transferred.",
                    HttpStatus.CONFLICT);
        }
        if (ownership.getActiveAgentId() != null
                && !ownership.getActiveAgentId().equals(actor.getUserId())
                && !isSupervisorOrManager(actor)) {
            throw new ApiException("Only the owning agent or a supervisor can transfer this conversation.", HttpStatus.FORBIDDEN);
        }
        if (targetAgentId.equals(ownership.getActiveAgentId())) {
            return toOwnershipDto(ownership, 0);
        }

        AgentRosterItemDto targetAgent = agentService.getAgentRosterItem(targetAgentId);
        Instant now = Instant.now();
        int acquired = workloadRepository.incrementConversationLoadIfUnderLimit(
                targetAgentId, targetAgent.getMaxConcurrentConversations(), now);
        if (acquired == 0) {
            throw new ApiException(
                    targetAgent.getFullName() + " has reached their maximum concurrent conversations.",
                    HttpStatus.CONFLICT);
        }

        UUID fromAgentId = ownership.getActiveAgentId();
        int updated;
        if (isRequestedSupervisorAssign) {
            long waitSec = ownership.getQueuedAt() != null && !now.isBefore(ownership.getQueuedAt())
                    ? Duration.between(ownership.getQueuedAt(), now).getSeconds() : 0L;
            String summary = ownership.getAiSummary() != null && !ownership.getAiSummary().isBlank()
                    ? ownership.getAiSummary() : buildConversationSummary(conversationId);
            updated = ownershipRepository.atomicTakeOver(
                    conversationId, ownership.getVersion(), targetAgentId, waitSec, summary, now);
        } else {
            updated = ownershipRepository.atomicTransfer(
                    conversationId, ownership.getVersion(), targetAgentId, now);
        }
        if (updated == 0) {
            workloadRepository.decrementConversationLoad(targetAgentId, now);
            throw new ApiException("Conversation ownership changed concurrently; please retry transfer.", HttpStatus.CONFLICT);
        }

        if (fromAgentId != null) {
            workloadRepository.decrementConversationLoad(fromAgentId, now);
        }
        ownership = ownershipRepository.findByConversationId(conversationId).orElseThrow();

        conversation.setOwnershipState(STATE_HUMAN_ACTIVE);
        conversation.setAiHandled(false);
        conversation.setStatus("ACTIVE");
        conversation.setAssignedAgentId(targetAgentId);
        conversation.setUpdatedAt(now);
        conversationRepository.save(conversation);

        if (isRequestedSupervisorAssign) {
            syncLinkedTicketOnTakeover(conversationId, targetAgent, actor);
        }

        saveSystemMessage(conversation, isRequestedSupervisorAssign
                ? "Supervisor assigned " + targetAgent.getFullName() + " to your conversation."
                : "Conversation transferred to " + targetAgent.getFullName() + ".");
        transferHistoryRepository.save(AgentTransferHistoryEntity.builder()
                .conversationId(conversationId)
                .fromOwnerType(isRequestedSupervisorAssign ? "AI" : "HUMAN")
                .fromAgentId(fromAgentId)
                .toOwnerType("HUMAN")
                .toAgentId(targetAgentId)
                .transferType(isRequestedSupervisorAssign ? "SUPERVISOR_ASSIGN" : "TRANSFER")
                .reason(reason != null && !reason.isBlank() ? reason.trim()
                        : (isRequestedSupervisorAssign ? "Supervisor assignment" : "Warm agent transfer"))
                .actorUserId(actor != null ? actor.getUserId() : null)
                .build());

        voiceHandoffBridge.notifyOwnershipChange(
                conversationId,
                STATE_HUMAN_ACTIVE,
                targetAgent.getFullName(),
                "Connecting you now to " + targetAgent.getFullName() + ".");

        auditService.record(
                actor,
                "CONVERSATION_TRANSFERRED",
                "conversation:" + conversationId,
                "from=" + fromAgentId + ", to=" + targetAgent.getEmail());

        ConversationOwnershipDto dto = toOwnershipDto(ownership, 0);
        publishWidgetOwnershipEvent(conversationId, dto);
        return dto;
    }

    @Transactional
    public ConversationOwnershipDto releaseBackToAi(
            UUID conversationId,
            String reason,
            AuthenticatedUserPrincipal actor) {
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conversation);

        if (STATE_AI_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())) {
            return toOwnershipDto(ownership, 0);
        }
        if (STATE_COMPLETED.equalsIgnoreCase(ownership.getOwnershipState())) {
            throw new ApiException("Completed conversations cannot be returned to AI.", HttpStatus.BAD_REQUEST);
        }
        if (STATE_HUMAN_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())
                && ownership.getActiveAgentId() != null
                && actor != null
                && !ownership.getActiveAgentId().equals(actor.getUserId())
                && !isSupervisorOrManager(actor)) {
            throw new ApiException("Only the owning agent or supervisor can release this conversation to AI.", HttpStatus.FORBIDDEN);
        }

        UUID fromAgentId = ownership.getActiveAgentId();
        Instant now = Instant.now();
        int updated = ownershipRepository.atomicReleaseToAi(conversationId, ownership.getVersion(), now);
        if (updated == 0) {
            throw new ApiException("Conversation ownership changed concurrently; please refresh.", HttpStatus.CONFLICT);
        }
        if (fromAgentId != null) {
            workloadRepository.decrementConversationLoad(fromAgentId, now);
        }
        ownership = ownershipRepository.findByConversationId(conversationId).orElseThrow();

        conversation.setOwnershipState(STATE_AI_ACTIVE);
        conversation.setAiHandled(true);
        conversation.setAssignedAgentId(null);
        conversation.setStatus("ACTIVE");
        conversationRepository.save(conversation);

        saveSystemMessage(conversation, "Human specialist handed the conversation back to CharanBrand AI.");
        transferHistoryRepository.save(AgentTransferHistoryEntity.builder()
                .conversationId(conversationId)
                .fromOwnerType("HUMAN")
                .fromAgentId(fromAgentId)
                .toOwnerType("AI")
                .transferType("RELEASE_TO_AI")
                .reason(reason != null && !reason.isBlank() ? reason.trim() : "Returned to AI assistant")
                .actorUserId(actor != null ? actor.getUserId() : null)
                .build());

        voiceHandoffBridge.notifyOwnershipChange(
                conversationId,
                STATE_AI_ACTIVE,
                null,
                "Returning you back to our AI assistant now.");

        auditService.record(
                actor,
                "CONVERSATION_RELEASED_TO_AI",
                "conversation:" + conversationId,
                "from=" + fromAgentId);

        ConversationOwnershipDto dto = toOwnershipDto(ownership, 0);
        publishWidgetOwnershipEvent(conversationId, dto);
        return dto;
    }

    @Transactional
    public ConversationOwnershipDto completeByAgent(
            UUID conversationId,
            String reason,
            AuthenticatedUserPrincipal actor) {
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conversation);
        if (STATE_COMPLETED.equalsIgnoreCase(ownership.getOwnershipState())) {
            return toOwnershipDto(ownership, 0);
        }
        if (STATE_HUMAN_ACTIVE.equalsIgnoreCase(ownership.getOwnershipState())
                && ownership.getActiveAgentId() != null
                && actor != null
                && !ownership.getActiveAgentId().equals(actor.getUserId())
                && !isSupervisorOrManager(actor)) {
            throw new ApiException("Only the owning agent or supervisor can complete this conversation.", HttpStatus.FORBIDDEN);
        }

        UUID fromAgentId = ownership.getActiveAgentId();
        Instant now = Instant.now();
        int updated = ownershipRepository.atomicComplete(conversationId, ownership.getVersion(), now);
        if (updated == 0) {
            throw new ApiException("Conversation ownership changed concurrently; please refresh.", HttpStatus.CONFLICT);
        }
        if (fromAgentId != null) {
            workloadRepository.decrementConversationLoad(fromAgentId, now);
        }
        ownership = ownershipRepository.findByConversationId(conversationId).orElseThrow();

        conversation.setOwnershipState(STATE_COMPLETED);
        conversation.setStatus("RESOLVED");
        conversation.setResolutionType("RESOLVED_BY_HUMAN");
        conversation.setAiHandled(false);
        conversation.setUpdatedAt(now);
        conversationRepository.save(conversation);

        String actorName = actor != null && actor.getFullName() != null ? actor.getFullName() : "Support Specialist";
        saveSystemMessage(conversation, actorName + " marked this conversation as resolved.");

        transferHistoryRepository.save(AgentTransferHistoryEntity.builder()
                .conversationId(conversationId)
                .fromOwnerType(fromAgentId != null ? "HUMAN" : "AI")
                .fromAgentId(fromAgentId)
                .toOwnerType("COMPLETED")
                .transferType("COMPLETE")
                .reason(reason != null && !reason.isBlank() ? reason.trim() : "Issue resolved")
                .actorUserId(actor != null ? actor.getUserId() : null)
                .build());

        ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(conversationId).ifPresent(ticket -> {
            if (!"RESOLVED".equalsIgnoreCase(ticket.getStatus()) && !"CLOSED".equalsIgnoreCase(ticket.getStatus())) {
                String oldStatus = ticket.getStatus();
                ticket.setStatus("RESOLVED");
                ticket.setResolvedAt(now);
                ticket.setUpdatedAt(now);
                ticketRepository.save(ticket);
                historyService.recordStatusTransition(
                        ticket.getId(), oldStatus, "RESOLVED", actor, "Conversation resolved by agent");
            }
        });

        voiceHandoffBridge.notifyOwnershipChange(conversationId, STATE_COMPLETED, null, null);
        auditService.record(
                actor,
                "CONVERSATION_COMPLETED",
                "conversation:" + conversationId,
                "reason=" + (reason != null ? reason : "Resolved"));

        ConversationOwnershipDto dto = toOwnershipDto(ownership, 0);
        publishWidgetOwnershipEvent(conversationId, dto);
        return dto;
    }

    @Transactional
    public void markCompleted(UUID conversationId) {
        if (conversationId == null) {
            return;
        }
        Optional<ConversationEntity> convOpt = conversationRepository.findById(conversationId);
        if (convOpt.isEmpty()) {
            return;
        }
        ConversationEntity conv = convOpt.get();
        ConversationOwnershipEntity ownership = ensureOwnershipRecord(conv);
        if (STATE_COMPLETED.equalsIgnoreCase(ownership.getOwnershipState())) {
            return;
        }
        UUID activeAgent = ownership.getActiveAgentId();
        Instant now = Instant.now();
        int updated = ownershipRepository.atomicComplete(conversationId, ownership.getVersion(), now);
        if (updated > 0 && activeAgent != null) {
            workloadRepository.decrementConversationLoad(activeAgent, now);
        }
        conv.setOwnershipState(STATE_COMPLETED);
        conversationRepository.save(conv);
        ConversationOwnershipEntity refreshed = ownershipRepository.findByConversationId(conversationId).orElse(ownership);
        publishWidgetOwnershipEvent(conversationId, toOwnershipDto(refreshed, 0));
    }

    @Transactional(readOnly = true)
    public Page<TakeoverQueueItemDto> listTakeoverQueue(String filterState, Pageable pageable) {
        Pageable bounded = PageRequest.of(
                Math.max(0, pageable.getPageNumber()),
                Math.min(100, Math.max(1, pageable.getPageSize())));
        Page<ConversationOwnershipEntity> page;
        if (filterState != null && !filterState.isBlank() && !"ALL".equalsIgnoreCase(filterState)) {
            String normalized = filterState.trim().toUpperCase(Locale.ROOT);
            page = STATE_HUMAN_REQUESTED.equals(normalized)
                    ? ownershipRepository.findByOwnershipStateOrderByQueuedAtAsc(STATE_HUMAN_REQUESTED, bounded)
                    : ownershipRepository.findByOwnershipStateInOrderByUpdatedAtDesc(List.of(normalized), bounded);
        } else {
            page = ownershipRepository.findByOwnershipStateInOrderByUpdatedAtDesc(QUEUE_STATES, bounded);
        }
        return enrichQueuePage(page);
    }

    @Transactional(readOnly = true)
    public List<AgentTransferHistoryDto> listTransferHistory(UUID conversationId) {
        List<AgentTransferHistoryEntity> items = transferHistoryRepository.findByConversationIdOrderByCreatedAtDesc(conversationId);
        Set<UUID> agentIds = items.stream()
                .flatMap(i -> java.util.stream.Stream.of(i.getFromAgentId(), i.getToAgentId()))
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, String> names = resolveAgentNames(agentIds);
        return items.stream().map(i -> AgentTransferHistoryDto.builder()
                .id(i.getId())
                .conversationId(i.getConversationId())
                .ticketId(i.getTicketId())
                .fromOwnerType(i.getFromOwnerType())
                .fromAgentId(i.getFromAgentId())
                .fromAgentName(i.getFromAgentId() != null ? names.getOrDefault(i.getFromAgentId(), "Agent") : null)
                .toOwnerType(i.getToOwnerType())
                .toAgentId(i.getToAgentId())
                .toAgentName(i.getToAgentId() != null ? names.getOrDefault(i.getToAgentId(), "Agent") : null)
                .transferType(i.getTransferType())
                .reason(i.getReason())
                .actorUserId(i.getActorUserId())
                .createdAt(i.getCreatedAt())
                .build()).toList();
    }

    @Transactional(readOnly = true)
    public PublicConversationPollDto pollPublicConversation(UUID conversationId, String customerHandle) {
        ConversationEntity conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        CustomerEntity customer = customerRepository.findById(conversation.getCustomerId())
                .orElseThrow(() -> new ApiException("Customer not found.", HttpStatus.NOT_FOUND));
        if (!matchesCustomerHandle(customer, customerHandle)) {
            throw new ApiException("Access denied for conversation handle.", HttpStatus.FORBIDDEN);
        }
        ConversationOwnershipEntity ownership = ownershipRepository.findByConversationId(conversationId).orElse(null);
        String state = ownership != null ? ownership.getOwnershipState() : (
                conversation.getOwnershipState() != null ? conversation.getOwnershipState() : STATE_AI_ACTIVE);
        UUID activeAgentId = ownership != null ? ownership.getActiveAgentId() : conversation.getAssignedAgentId();
        String agentName = activeAgentId != null ? userRepository.findById(activeAgentId).map(TenantUserEntity::getFullName).orElse(null) : null;

        int waitMinutes = 0;
        if (STATE_HUMAN_REQUESTED.equalsIgnoreCase(state)) {
            waitMinutes = 3;
        }
        List<PublicMessageDto> messages = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                .map(m -> PublicMessageDto.builder()
                        .id(m.getId())
                        .senderType(m.getSenderType())
                        .senderName(m.getSenderName())
                        .content(m.getContent())
                        .createdAt(m.getCreatedAt())
                        .build())
                .toList();

        return PublicConversationPollDto.builder()
                .conversationId(conversationId)
                .ownershipState(state)
                .activeAgentId(activeAgentId)
                .activeAgentName(agentName)
                .estimatedWaitMinutes(waitMinutes)
                .stateSequence(ownership != null && ownership.getStateSequence() != null ? ownership.getStateSequence() : 1L)
                .messages(messages)
                .build();
    }

    private Page<TakeoverQueueItemDto> enrichQueuePage(Page<ConversationOwnershipEntity> page) {
        if (page.isEmpty()) {
            return page.map(o -> null);
        }
        List<UUID> convIds = page.getContent().stream().map(ConversationOwnershipEntity::getConversationId).toList();
        Map<UUID, ConversationEntity> convMap = conversationRepository.findAllById(convIds).stream()
                .collect(Collectors.toMap(ConversationEntity::getId, Function.identity()));
        Set<UUID> customerIds = convMap.values().stream().map(ConversationEntity::getCustomerId).collect(Collectors.toSet());
        Map<UUID, CustomerEntity> customerMap = customerIds.isEmpty() ? Map.of() : customerRepository.findAllById(customerIds).stream()
                .collect(Collectors.toMap(CustomerEntity::getId, Function.identity()));
        Set<UUID> agentIds = page.getContent().stream()
                .map(ConversationOwnershipEntity::getActiveAgentId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, String> agentNames = resolveAgentNames(agentIds);

        Map<UUID, TicketEntity> latestTicketByConv = ticketRepository.findByConversationIdInOrderByCreatedAtDesc(convIds).stream()
                .collect(Collectors.toMap(TicketEntity::getConversationId, Function.identity(), (a, b) -> a));
        Map<UUID, String> latestMsgByConv = messageRepository.findByConversationIdInOrderByCreatedAtAsc(convIds).stream()
                .collect(Collectors.toMap(ConversationMessageEntity::getConversationId, ConversationMessageEntity::getContent, (first, second) -> second));

        Instant now = Instant.now();
        return page.map(o -> {
            ConversationEntity conv = convMap.get(o.getConversationId());
            CustomerEntity cust = conv != null ? customerMap.get(conv.getCustomerId()) : null;
            TicketEntity ticket = latestTicketByConv.get(o.getConversationId());
            long waitSec = o.getQueuedAt() != null && !now.isBefore(o.getQueuedAt())
                    ? Duration.between(o.getQueuedAt(), now).getSeconds()
                    : 0L;
            return TakeoverQueueItemDto.builder()
                    .conversationId(o.getConversationId())
                    .customerId(cust != null ? cust.getId() : null)
                    .customerName(cust != null ? cust.getFullName() : "Customer")
                    .customerHandle(resolveCustomerHandle(cust))
                    .channelType(conv != null ? conv.getChannelType() : "WEB_TEXT_CHAT")
                    .ownershipState(o.getOwnershipState())
                    .activeAgentId(o.getActiveAgentId())
                    .activeAgentName(o.getActiveAgentId() != null ? agentNames.getOrDefault(o.getActiveAgentId(), "Agent") : null)
                    .escalationReason(o.getEscalationReason())
                    .aiSummary(o.getAiSummary() != null ? o.getAiSummary() : (conv != null ? conv.getSummary() : null))
                    .queuedAt(o.getQueuedAt())
                    .waitSeconds(waitSec)
                    .stateSequence(o.getStateSequence() != null ? o.getStateSequence() : 1L)
                    .version(o.getVersion() != null ? o.getVersion() : 0L)
                    .linkedTicketNumber(ticket != null ? ticket.getTicketNumber() : null)
                    .linkedTicketPriority(ticket != null ? ticket.getPriority() : null)
                    .latestMessagePreview(latestMsgByConv.get(o.getConversationId()))
                    .build();
        });
    }

    private ConversationOwnershipEntity ensureOwnershipRecord(ConversationEntity conversation) {
        return ownershipRepository.findByConversationId(conversation.getId())
                .orElseGet(() -> {
                    String initialState = conversation.getOwnershipState() != null && !conversation.getOwnershipState().isBlank()
                            ? conversation.getOwnershipState()
                            : (Boolean.TRUE.equals(conversation.getAiHandled()) ? STATE_AI_ACTIVE : STATE_HUMAN_REQUESTED);
                    return ownershipRepository.save(ConversationOwnershipEntity.builder()
                            .conversationId(conversation.getId())
                            .ownershipState(initialState)
                            .activeAgentId(conversation.getAssignedAgentId())
                            .aiSummary(conversation.getSummary())
                            .queuedAt(conversation.getQueuedForHumanAt())
                            .stateSequence(1L)
                            .build());
                });
    }

    private void syncLinkedTicketOnTakeover(
            UUID conversationId,
            AgentRosterItemDto agent,
            AuthenticatedUserPrincipal actor) {
        ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(conversationId).ifPresent(ticket -> {
            if (ticket.getAssignedAgentId() == null) {
                ticket.setAssignedAgentId(agent.getUserId());
                if ("OPEN".equalsIgnoreCase(ticket.getStatus()) || "NEW".equalsIgnoreCase(ticket.getStatus())) {
                    String prev = ticket.getStatus();
                    ticket.setStatus("ASSIGNED");
                    ticket.setAssignedAt(Instant.now());
                    if (ticket.getFirstAssignedAt() == null) {
                        ticket.setFirstAssignedAt(Instant.now());
                    }
                    ticket.setAssignmentMethod("TAKEOVER");
                    historyService.recordStatusTransition(
                            ticket.getId(), prev, "ASSIGNED", actor, "Assigned via live conversation takeover");
                }
                ticketRepository.save(ticket);
            }
        });
    }

    private boolean matchesCustomerHandle(CustomerEntity customer, String handle) {
        if (customer == null || handle == null || handle.isBlank()) {
            return false;
        }
        String clean = handle.trim();
        return clean.equalsIgnoreCase(customer.getPrimaryPhone())
                || clean.equalsIgnoreCase(customer.getPrimaryEmail())
                || clean.equalsIgnoreCase(customer.getInternalCode());
    }

    private String resolveCustomerHandle(CustomerEntity customer) {
        if (customer == null) {
            return null;
        }
        if (customer.getPrimaryPhone() != null && !customer.getPrimaryPhone().isBlank()) {
            return customer.getPrimaryPhone();
        }
        if (customer.getPrimaryEmail() != null && !customer.getPrimaryEmail().isBlank()) {
            return customer.getPrimaryEmail();
        }
        return customer.getInternalCode();
    }

    private String buildConversationSummary(UUID conversationId) {
        List<ConversationMessageEntity> messages = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
        if (messages.isEmpty()) {
            return "Customer initiated support conversation and requested human assistance.";
        }
        int start = Math.max(0, messages.size() - 6);
        return messages.subList(start, messages.size()).stream()
                .map(m -> m.getSenderType() + ": " + truncate(m.getContent(), 140))
                .collect(Collectors.joining(" | "));
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        String clean = s.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max - 3) + "...";
    }

    private void saveSystemMessage(ConversationEntity conversation, String text) {
        ConversationMessageEntity saved = messageRepository.save(ConversationMessageEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(conversation.getId())
                .senderType("SYSTEM")
                .senderId("OWNERSHIP_STATE_MACHINE")
                .senderName("System")
                .channelType(conversation.getChannelType())
                .content(text)
                .build());
        publishWidgetMessageEvent(saved);
    }

    private void publishWidgetMessageEvent(ConversationMessageEntity msg) {
        if (stompMessagingTemplate == null || msg == null) {
            return;
        }
        try {
            Map<String, Object> msgPayload = new java.util.HashMap<>();
            msgPayload.put("id", msg.getId());
            msgPayload.put("conversationId", msg.getConversationId());
            msgPayload.put("senderType", msg.getSenderType());
            msgPayload.put("senderName", msg.getSenderName());
            msgPayload.put("content", msg.getContent());
            msgPayload.put("attachments", List.of());
            msgPayload.put("createdAt", msg.getCreatedAt() != null ? msg.getCreatedAt().toString() : Instant.now().toString());

            Map<String, Object> event = new java.util.HashMap<>();
            event.put("type", "MESSAGE");
            event.put("message", msgPayload);
            stompMessagingTemplate.convertAndSend("/topic/support/conversations/" + msg.getConversationId(), event);
        } catch (Exception ex) {
            log.debug("Optional widget STOMP broadcast skipped: {}", ex.getMessage());
        }
    }

    private void publishWidgetOwnershipEvent(UUID conversationId, ConversationOwnershipDto ownershipDto) {
        if (stompMessagingTemplate == null || conversationId == null || ownershipDto == null) {
            return;
        }
        Runnable sendFn = () -> {
            try {
                Map<String, Object> event = new java.util.HashMap<>();
                event.put("type", "OWNERSHIP");
                event.put("ownership", ownershipDto);
                stompMessagingTemplate.convertAndSend("/topic/support/conversations/" + conversationId, event);
            } catch (Exception ex) {
                log.debug("Optional widget STOMP ownership broadcast skipped: {}", ex.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendFn.run();
                }
            });
        } else {
            sendFn.run();
        }
    }

    private Map<UUID, String> resolveAgentNames(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(TenantUserEntity::getId, TenantUserEntity::getFullName));
    }

    private boolean isSupervisorOrManager(AuthenticatedUserPrincipal actor) {
        if (actor == null || actor.getRoles() == null) {
            return false;
        }
        return actor.getRoles().stream().anyMatch(r ->
                "SUPERVISOR".equalsIgnoreCase(r)
                        || "SUPPORT_MANAGER".equalsIgnoreCase(r)
                        || "ORG_ADMIN".equalsIgnoreCase(r));
    }

    private ConversationOwnershipDto toOwnershipDto(ConversationOwnershipEntity o, int estimatedWaitMinutes) {
        String agentName = o.getActiveAgentId() != null
                ? userRepository.findById(o.getActiveAgentId()).map(TenantUserEntity::getFullName).orElse(null)
                : null;
        return ConversationOwnershipDto.builder()
                .conversationId(o.getConversationId())
                .ownershipState(o.getOwnershipState())
                .activeAgentId(o.getActiveAgentId())
                .activeAgentName(agentName)
                .previousAgentId(o.getPreviousAgentId())
                .escalationReason(o.getEscalationReason())
                .aiSummary(o.getAiSummary())
                .queuedAt(o.getQueuedAt())
                .takenOverAt(o.getTakenOverAt())
                .releasedAt(o.getReleasedAt())
                .completedAt(o.getCompletedAt())
                .queueWaitSeconds(o.getQueueWaitSeconds() != null ? o.getQueueWaitSeconds() : 0L)
                .stateSequence(o.getStateSequence() != null ? o.getStateSequence() : 1L)
                .version(o.getVersion() != null ? o.getVersion() : 0L)
                .estimatedWaitMinutes(estimatedWaitMinutes)
                .build();
    }
}
