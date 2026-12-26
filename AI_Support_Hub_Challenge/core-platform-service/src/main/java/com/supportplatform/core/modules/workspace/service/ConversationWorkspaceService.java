package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient;
import com.supportplatform.core.modules.workspace.dto.response.ConversationWorkspaceDtos.ConversationDetailDto;
import com.supportplatform.core.modules.workspace.dto.response.ConversationWorkspaceDtos.ConversationMessageDto;
import com.supportplatform.core.modules.workspace.dto.response.ConversationWorkspaceDtos.ConversationSummaryDto;
import com.supportplatform.core.modules.workspace.dto.response.ConversationWorkspaceDtos.ConversationToolCallDto;
import com.supportplatform.core.modules.workspace.dto.response.ConversationWorkspaceDtos.LinkedTicketBadgeDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 100% JPA Repository-backed Conversation Archive, AI Summarizer & Tool-Call Ledger Service.
 */
@Slf4j
@Service
public class ConversationWorkspaceService {

    private static final java.security.SecureRandom SECURE_RANDOM = new java.security.SecureRandom();

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final ConversationToolCallRepository toolCallRepository;
    private final CustomerRepository customerRepository;
    private final TicketRepository ticketRepository;
    private final AiOrchestratorHttpClient aiOrchestratorHttpClient;
    private final TransactionTemplate transactionTemplate;
    private final DepartmentRepository departmentRepository;

    @Autowired
    public ConversationWorkspaceService(
            ConversationRepository conversationRepository,
            ConversationMessageRepository messageRepository,
            ConversationToolCallRepository toolCallRepository,
            CustomerRepository customerRepository,
            TicketRepository ticketRepository,
            AiOrchestratorHttpClient aiOrchestratorHttpClient,
            TransactionTemplate transactionTemplate,
            DepartmentRepository departmentRepository) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.toolCallRepository = toolCallRepository;
        this.customerRepository = customerRepository;
        this.ticketRepository = ticketRepository;
        this.aiOrchestratorHttpClient = aiOrchestratorHttpClient;
        this.transactionTemplate = transactionTemplate;
        this.departmentRepository = departmentRepository;
    }

    public ConversationWorkspaceService(
            ConversationRepository conversationRepository,
            ConversationMessageRepository messageRepository,
            ConversationToolCallRepository toolCallRepository,
            CustomerRepository customerRepository,
            TicketRepository ticketRepository,
            AiOrchestratorHttpClient aiOrchestratorHttpClient) {
        this(conversationRepository, messageRepository, toolCallRepository,
                customerRepository, ticketRepository, aiOrchestratorHttpClient, null, null);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ConversationSummaryDto> listConversations(
            String channelType, String resolutionType, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        boolean hasChannel = channelType != null && !channelType.isBlank() && !"ALL".equalsIgnoreCase(channelType);
        boolean hasResolution = resolutionType != null && !resolutionType.isBlank() && !"ALL".equalsIgnoreCase(resolutionType);

        Page<ConversationEntity> convPage;
        if (hasChannel && hasResolution) {
            convPage = conversationRepository.findByChannelTypeAndResolutionTypeOrderByUpdatedAtDesc(
                    channelType.trim().toUpperCase(), resolutionType.trim().toUpperCase(), pageable);
        } else if (hasChannel) {
            convPage = conversationRepository.findByChannelTypeOrderByUpdatedAtDesc(
                    channelType.trim().toUpperCase(), pageable);
        } else if (hasResolution) {
            convPage = conversationRepository.findByResolutionTypeOrderByUpdatedAtDesc(
                    resolutionType.trim().toUpperCase(), pageable);
        } else {
            convPage = conversationRepository.findAllByOrderByUpdatedAtDesc(pageable);
        }

        List<ConversationEntity> conversations = convPage.getContent();
        if (conversations.isEmpty()) {
            return PagedResponse.of(convPage, List.of());
        }

        List<UUID> convIds = conversations.stream().map(ConversationEntity::getId).toList();
        Set<UUID> customerIds = conversations.stream().map(ConversationEntity::getCustomerId).collect(Collectors.toSet());

        // Batch-load all related metadata in 4 constant queries (eliminating N+1 query storms)
        Map<UUID, String> customerNames = new HashMap<>();
        customerRepository.findAllById(customerIds)
                .forEach(c -> customerNames.put(c.getId(), c.getFullName()));

        Map<UUID, Integer> msgCounts = toCountMap(messageRepository.countByConversationIdIn(convIds));
        Map<UUID, Integer> toolCounts = toCountMap(toolCallRepository.countByConversationIdIn(convIds));

        Map<UUID, LinkedTicketBadgeDto> latestTicketByConv = new HashMap<>();
        for (TicketEntity t : ticketRepository.findByConversationIdInOrderByCreatedAtDesc(convIds)) {
            latestTicketByConv.putIfAbsent(t.getConversationId(), toTicketBadge(t));
        }

        List<ConversationSummaryDto> items = conversations.stream()
                .map(c -> toSummaryDto(
                        c,
                        customerNames.getOrDefault(c.getCustomerId(), "Customer"),
                        msgCounts.getOrDefault(c.getId(), 0),
                        toolCounts.getOrDefault(c.getId(), 0),
                        latestTicketByConv.get(c.getId())))
                .toList();
        return PagedResponse.of(convPage, items);
    }

    @Transactional(readOnly = true)
    public ConversationDetailDto getConversationDetail(UUID conversationId) {
        ConversationEntity conv = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));

        List<ConversationMessageDto> messages = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId)
                .stream()
                .map(m -> {
                    List<Map<String, Object>> sources = null;
                    Double conf = null;
                    if (m.getMetadataJson() != null && !m.getMetadataJson().isBlank()) {
                        try {
                            var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(m.getMetadataJson());
                            if (node.has("sources") && node.get("sources").isArray()) {
                                sources = new com.fasterxml.jackson.databind.ObjectMapper().convertValue(
                                        node.get("sources"),
                                        new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
                            }
                            if (node.has("confidenceScore") && node.get("confidenceScore").isNumber()) {
                                conf = node.get("confidenceScore").asDouble();
                            }
                        } catch (Exception ignored) {}
                    }
                    return ConversationMessageDto.builder()
                            .id(m.getId())
                            .senderType(m.getSenderType())
                            .senderName(m.getSenderName())
                            .channelType(m.getChannelType())
                            .content(m.getContent())
                            .sources(sources)
                            .confidenceScore(conf)
                            .createdAtUtc(m.getCreatedAt() != null ? m.getCreatedAt().toString() : null)
                            .build();
                })
                .toList();

        List<ConversationToolCallDto> toolCalls = toolCallRepository.findByConversationIdOrderByCreatedAtAsc(conversationId)
                .stream()
                .map(t -> ConversationToolCallDto.builder()
                        .id(t.getId())
                        .ticketId(t.getTicketId())
                        .toolName(t.getToolName())
                        .riskLevel(t.getRiskLevel())
                        .status(t.getStatus())
                        .sanitizedInput(t.getSanitizedInput())
                        .verifiedOutput(t.getVerifiedOutput())
                        .latencyMs(t.getLatencyMs() != null ? t.getLatencyMs() : 0)
                        .createdAtUtc(t.getCreatedAt() != null ? t.getCreatedAt().toString() : null)
                        .build())
                .toList();

        String customerName = customerRepository.findById(conv.getCustomerId())
                .map(CustomerEntity::getFullName)
                .orElse("Customer");
        LinkedTicketBadgeDto linkedTicket = ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(conv.getId())
                .map(this::toTicketBadge)
                .orElse(null);

        return ConversationDetailDto.builder()
                .conversation(toSummaryDto(conv, customerName, messages.size(), toolCalls.size(), linkedTicket))
                .messages(messages)
                .toolCalls(toolCalls)
                .build();
    }

    /**
     * Executes LLM summarization HTTP call strictly outside any DB transaction
     * so HikariCP connections are never held open during AI inference.
     */
    public ConversationDetailDto regenerateSummary(UUID conversationId) {
        record SummaryInput(String channelType, List<Map<String, String>> transcript, List<String> toolNames, int msgCount) {}

        SummaryInput input = runInTx(() -> {
            ConversationEntity conv = conversationRepository.findById(conversationId)
                    .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
            List<ConversationMessageEntity> msgs = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
            List<ConversationToolCallEntity> calls = toolCallRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);

            List<Map<String, String>> transcript = msgs.stream()
                    .map(m -> Map.of(
                            "role", "CUSTOMER".equalsIgnoreCase(m.getSenderType()) ? "user" : "assistant",
                            "content", m.getContent()))
                    .toList();
            List<String> toolNames = calls.stream()
                    .map(t -> t.getToolName() + " (" + t.getStatus() + ")")
                    .toList();
            return new SummaryInput(conv.getChannelType(), transcript, toolNames, msgs.size());
        });

        // Remote HTTP call runs OUTSIDE any database transaction
        var summaryOpt = aiOrchestratorHttpClient.summarizeConversation(
                TenantContextHolder.getTenantSchemaOrDefault(),
                conversationId,
                input.channelType(),
                input.transcript(),
                input.toolNames());

        return runInTx(() -> {
            ConversationEntity conv = conversationRepository.findById(conversationId)
                    .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
            if (summaryOpt.isPresent()) {
                String generatedSummary = summaryOpt.get().getSummary();
                conv.setSummary(generatedSummary);
                conv.setDetectedIntent(summaryOpt.get().getDetectedIntent());
                conv.setSentiment(summaryOpt.get().getSentiment());

                // Domain- & language-agnostic safety net: use the structured boolean from the AI summarizer
                // (falling back to text parsing only when older payloads omit the field).
                Boolean structuredFollowUp = summaryOpt.get().getRequiresHumanFollowUp();
                boolean needsHumanFollowUp = structuredFollowUp != null
                        ? structuredFollowUp
                        : indicatesHumanFollowUpRequired(generatedSummary);
                if (needsHumanFollowUp
                        && departmentRepository != null
                        && ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(conversationId).isEmpty()) {
                    departmentRepository.findFirstByOrderByIsDefaultDescCreatedAtAsc().ifPresent(dept -> {
                        String subject = "Follow-Up Required: "
                                + (generatedSummary.length() > 105 ? generatedSummary.substring(0, 105) + "..." : generatedSummary);
                        ticketRepository.save(TicketEntity.builder()
                                .id(UUID.randomUUID())
                                .ticketNumber("TKT-" + (10000 + SECURE_RANDOM.nextInt(89999)))
                                .customerId(conv.getCustomerId())
                                .conversationId(conversationId)
                                .departmentId(dept.getId())
                                .categoryCode("GENERAL")
                                .sourceChannel(conv.getChannelType() != null ? conv.getChannelType() : "WEB_TEXT_CHAT")
                                .priority("HIGH")
                                .status("OPEN")
                                .subject(subject)
                                .build());
                        conv.setAiHandled(false);
                        conv.setResolutionType("ESCALATED_TO_HUMAN");
                        log.info("Auto-created follow-up ticket for unresolved conversationId={}", conversationId);
                    });
                }
            } else {
                String fallback = "Interaction (" + input.msgCount() + " messages via " + conv.getChannelType() + "). "
                        + (input.toolNames().isEmpty()
                        ? "Resolved directly by AI Q&A with no ticket required."
                        : "Actions recorded: " + String.join(", ", input.toolNames()) + ".");
                conv.setSummary(fallback);
            }
            conversationRepository.save(conv);
            return getConversationDetail(conversationId);
        });
    }

    /**
     * Triggers full executive AI summarization asynchronously right after a voice call ends
     * so the Conversations tab displays the finalized summary immediately without manual refresh.
     */
    public void triggerAsyncPostCallSummary(String tenantSchema, UUID conversationId) {
        if (tenantSchema == null || tenantSchema.isBlank() || conversationId == null) {
            return;
        }
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            TenantContextHolder.setTenantSchema(tenantSchema);
            try {
                regenerateSummary(conversationId);
            } catch (Exception ex) {
                log.debug("Async post-call summary skipped for conversationId={}: {}", conversationId, ex.getMessage());
            } finally {
                TenantContextHolder.clear();
            }
        });
    }

    protected boolean indicatesHumanFollowUpRequired(String summary) {
        if (summary == null || summary.isBlank()) {
            return false;
        }
        String lower = summary.toLowerCase();
        if (lower.contains("no human follow-up")
                || lower.contains("no follow-up is needed")
                || lower.contains("no follow-up required")
                || lower.contains("human follow-up is not needed")
                || lower.contains("human follow-up is not required")) {
            return false;
        }
        return lower.contains("human follow-up is needed")
                || lower.contains("human follow-up is required")
                || lower.contains("follow-up is needed")
                || lower.contains("follow-up is required")
                || lower.contains("requires human")
                || lower.contains("manual follow-up")
                || lower.contains("needs human")
                || lower.contains("unresolved");
    }

    private <T> T runInTx(Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    private Map<UUID, Integer> toCountMap(List<Object[]> rows) {
        Map<UUID, Integer> map = new HashMap<>();
        if (rows != null) {
            for (Object[] row : rows) {
                if (row != null && row.length >= 2 && row[0] instanceof UUID id && row[1] instanceof Number cnt) {
                    map.put(id, cnt.intValue());
                }
            }
        }
        return map;
    }

    private ConversationSummaryDto toSummaryDto(
            ConversationEntity c,
            String customerName,
            int msgCount,
            int toolCount,
            LinkedTicketBadgeDto linkedTicket) {
        return ConversationSummaryDto.builder()
                .id(c.getId())
                .customerId(c.getCustomerId())
                .customerName(customerName)
                .channelType(c.getChannelType())
                .status(c.getStatus())
                .aiHandled(Boolean.TRUE.equals(c.getAiHandled()))
                .ownershipState(c.getOwnershipState() != null && !c.getOwnershipState().isBlank()
                        ? c.getOwnershipState()
                        : (Boolean.TRUE.equals(c.getAiHandled()) ? "AI_ACTIVE" : "HUMAN_REQUESTED"))
                .assignedAgentId(c.getAssignedAgentId())
                .summary(c.getSummary())
                .detectedIntent(c.getDetectedIntent())
                .sentiment(c.getSentiment() != null ? c.getSentiment() : "NEUTRAL")
                .resolutionType(c.getResolutionType() != null ? c.getResolutionType() : "OPEN")
                .durationSeconds(c.getDurationSeconds() != null ? c.getDurationSeconds() : 0)
                .creditsBilled(c.getCreditsBilled() != null ? c.getCreditsBilled() : BigDecimal.ZERO)
                .messageCount(msgCount)
                .toolCallCount(toolCount)
                .linkedTicket(linkedTicket)
                .createdAtUtc(c.getCreatedAt() != null ? c.getCreatedAt().toString() : null)
                .updatedAtUtc(c.getUpdatedAt() != null ? c.getUpdatedAt().toString() : null)
                .build();
    }

    private LinkedTicketBadgeDto toTicketBadge(TicketEntity t) {
        return LinkedTicketBadgeDto.builder()
                .ticketId(t.getId())
                .ticketNumber(t.getTicketNumber())
                .status(t.getStatus())
                .priority(t.getPriority())
                .subject(t.getSubject())
                .build();
    }
}
