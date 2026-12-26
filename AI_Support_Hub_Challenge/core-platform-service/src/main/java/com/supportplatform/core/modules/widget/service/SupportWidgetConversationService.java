package com.supportplatform.core.modules.widget.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.widget.dto.SupportWidgetCustomerContext;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.CreateTicketFromConversationRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.RequestHumanHandoffRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.SendMessageRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetAttachmentDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetConversationDetailDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetConversationSummaryDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetCreateTicketResponseDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetHandoffResponseDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetMessageDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetTicketSummaryDto;
import com.supportplatform.core.modules.widget.entity.ConversationAttachmentEntity;
import com.supportplatform.core.modules.widget.repository.ConversationAttachmentRepository;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.TicketAttachmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.TicketAttachmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import com.supportplatform.core.modules.workspace.service.CustomerPostCallNotificationService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Manages customer web chat widget conversations, history, real-time messages, and ticket escalations
 * inside the verified tenant schema.
 */
@Service
@RequiredArgsConstructor
public class SupportWidgetConversationService {

    private static final String CHANNEL_WEB_CHAT = "WEB_TEXT_CHAT";
    private static final Map<String, String> WIDGET_CATEGORY_MAP = Map.of(
            "ORDER", "DELIVERY",
            "RETURN_REFUND", "BILLING",
            "PAYMENT", "BILLING",
            "PRODUCT", "DELIVERY",
            "GENERAL", "GENERAL"
    );

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final ConversationAttachmentRepository attachmentRepository;
    private final TicketRepository ticketRepository;
    private final TicketAttachmentRepository ticketAttachmentRepository;
    private final TicketManagementService ticketManagementService;
    private final ConversationOwnershipService ownershipService;
    private final SupportWidgetAttachmentService attachmentService;
    private static final ObjectMapper METADATA_MAPPER = new ObjectMapper();

    private final SupportWidgetAiService widgetAiService;
    private final SimpMessagingTemplate messagingTemplate;

    @Autowired(required = false)
    private CustomerPostCallNotificationService customerNotificationService;

    @Transactional
    public WidgetConversationDetailDto createConversation(SupportWidgetCustomerContext ctx, String requestedTitle) {
        String title = (requestedTitle != null && !requestedTitle.isBlank())
                ? requestedTitle.trim()
                : "New Support Chat";
        String firstName = extractFirstName(ctx.name());
        String greeting = "Hi " + firstName
                + "! Welcome to " + ctx.organization().getName()
                + " Support. Ask me about orders, tracking, returns, or attach a screenshot — I'm here to help.";

        ConversationEntity savedConv = conversationRepository.save(ConversationEntity.builder()
                .id(UUID.randomUUID())
                .customerId(ctx.customerId())
                .channelType(CHANNEL_WEB_CHAT)
                .status("OPEN")
                .aiHandled(true)
                .ownershipState(ConversationOwnershipService.STATE_AI_ACTIVE)
                .sentiment("NEUTRAL")
                .resolutionType("OPEN")
                .title(title)
                .summary(title)
                .lastMessagePreview(greeting)
                .build());

        ConversationMessageEntity welcomeMsg = messageRepository.save(ConversationMessageEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(savedConv.getId())
                .senderType("AI")
                .senderName("Chatmerce AI")
                .channelType(CHANNEL_WEB_CHAT)
                .content(greeting)
                .build());

        return buildConversationDetailDto(ctx, savedConv, List.of(toMessageDto(welcomeMsg, List.of())), List.of(), null);
    }

    @Transactional(readOnly = true)
    public List<WidgetConversationSummaryDto> listConversations(SupportWidgetCustomerContext ctx, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100));
        Page<ConversationEntity> convPage = conversationRepository.findByCustomerIdOrderByUpdatedAtDesc(ctx.customerId(), pageable);
        List<ConversationEntity> conversations = convPage.getContent();
        if (conversations.isEmpty()) {
            return List.of();
        }

        List<UUID> convIds = conversations.stream().map(ConversationEntity::getId).toList();
        Map<UUID, TicketEntity> latestTicketByConv = ticketRepository
                .findByConversationIdInOrderByCreatedAtDesc(convIds)
                .stream()
                .collect(Collectors.toMap(
                        TicketEntity::getConversationId,
                        t -> t,
                        (first, second) -> first
                ));

        return conversations.stream()
                .map(c -> toSummaryDto(ctx, c, latestTicketByConv.get(c.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public WidgetConversationDetailDto getConversation(SupportWidgetCustomerContext ctx, UUID conversationId) {
        ConversationEntity conv = requireOwnedConversation(ctx.customerId(), conversationId);
        List<WidgetMessageDto> messages = loadMessagesWithAttachments(conv.getId());
        List<WidgetTicketSummaryDto> tickets = ticketRepository
                .findByConversationIdInOrderByCreatedAtDesc(List.of(conv.getId()))
                .stream()
                .map(this::toTicketDto)
                .toList();
        WidgetTicketSummaryDto latestTicket = tickets.isEmpty() ? null : tickets.get(0);
        return buildConversationDetailDto(ctx, conv, messages, tickets, latestTicket);
    }

    @Transactional(readOnly = true)
    public List<WidgetMessageDto> getMessages(SupportWidgetCustomerContext ctx, UUID conversationId) {
        requireOwnedConversation(ctx.customerId(), conversationId);
        return loadMessagesWithAttachments(conversationId);
    }

    @Transactional
    public WidgetMessageDto sendMessage(
            SupportWidgetCustomerContext ctx,
            UUID conversationId,
            SendMessageRequest req) {
        ConversationEntity conv = requireOwnedConversation(ctx.customerId(), conversationId);

        String content = (req != null && req.getContent() != null) ? req.getContent().trim() : "";
        List<UUID> attachmentIds = req != null ? req.getAttachmentIds() : null;
        if (content.isEmpty() && (attachmentIds == null || attachmentIds.isEmpty())) {
            throw new ApiException("Message content or attachment is required.", HttpStatus.BAD_REQUEST);
        }

        ConversationMessageEntity savedMsg = messageRepository.save(ConversationMessageEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(conv.getId())
                .senderType("CUSTOMER")
                .senderId(ctx.customerId().toString())
                .senderName(ctx.name())
                .channelType(CHANNEL_WEB_CHAT)
                .content(content.isEmpty() ? "(Attachment)" : content)
                .build());

        List<ConversationAttachmentEntity> linked = attachmentService.linkAttachmentsToMessage(
                conv.getId(), ctx.customerId(), attachmentIds, savedMsg.getId());
        List<WidgetAttachmentDto> attachmentDtos = linked.stream()
                .map(attachmentService::toDto)
                .toList();

        if ((conv.getTitle() == null || "New Support Chat".equals(conv.getTitle())) && !content.isBlank()) {
            String derived = content.length() > 48 ? content.substring(0, 45) + "..." : content;
            conv.setTitle(derived);
            conv.setSummary(derived);
        }
        String preview = !content.isBlank()
                ? (content.length() > 140 ? content.substring(0, 137) + "..." : content)
                : "Sent " + linked.size() + " attachment(s)";
        conv.setLastMessagePreview(preview);
        conv.setUpdatedAt(Instant.now());
        conversationRepository.save(conv);

        WidgetMessageDto dto = toMessageDto(savedMsg, attachmentDtos);
        List<String> attachmentNames = linked.stream()
                .map(ConversationAttachmentEntity::getOriginalFilename)
                .toList();
        String tenantSchema = ctx.organization().getTenantSchema();

        Runnable postCommitActions = () -> {
            Map<String, Object> event = new HashMap<>();
            event.put("type", "MESSAGE");
            event.put("message", dto);
            messagingTemplate.convertAndSend("/topic/support/conversations/" + conv.getId(), event);

            widgetAiService.generateAndPublishAiReply(
                    tenantSchema,
                    conv.getId(),
                    ctx.externalCustomerId(),
                    ctx.name(),
                    ctx.email(),
                    content,
                    attachmentNames
            );
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    postCommitActions.run();
                }
            });
        } else {
            postCommitActions.run();
        }

        return dto;
    }

    @Transactional
    public WidgetCreateTicketResponseDto createTicketFromConversation(
            SupportWidgetCustomerContext ctx,
            UUID conversationId,
            CreateTicketFromConversationRequest req) {
        ConversationEntity conv = requireOwnedConversation(ctx.customerId(), conversationId);

        String subject = (req != null && req.getSubject() != null && !req.getSubject().isBlank())
                ? req.getSubject().trim()
                : (conv.getTitle() != null && !conv.getTitle().isBlank() ? conv.getTitle() : "Customer Support Request");
        String rawCategory = (req != null && req.getCategory() != null) ? req.getCategory().trim().toUpperCase() : "GENERAL";
        String mappedCategory = WIDGET_CATEGORY_MAP.getOrDefault(rawCategory, rawCategory);
        String priority = (req != null && req.getPriority() != null && !req.getPriority().isBlank())
                ? req.getPriority().trim().toUpperCase()
                : "MEDIUM";
        String extraNotes = (req != null && req.getDescription() != null) ? req.getDescription().trim() : "";

        TicketEntity ticket = ticketManagementService.createInteractionTicket(
                ctx.customerId(),
                conv.getId(),
                CHANNEL_WEB_CHAT,
                priority,
                "OPEN",
                subject,
                mappedCategory
        );

        String transcriptSummary = buildTranscriptSummary(conv.getId());
        String fullResolutionSummary = extraNotes.isBlank()
                ? transcriptSummary
                : extraNotes + (transcriptSummary.isBlank() ? "" : "\n\nConversation:\n" + transcriptSummary);
        if (!fullResolutionSummary.isBlank()) {
            ticket.setResolutionSummary(fullResolutionSummary);
            ticket = ticketRepository.save(ticket);
        }

        copyConversationAttachmentsToTicket(conv.getId(), ticket.getId(), ctx);

        conv.setStatus("TICKET_CREATED");
        conv.setLastMessagePreview("Ticket " + ticket.getTicketNumber() + " created");
        conv.setUpdatedAt(Instant.now());
        conversationRepository.save(conv);

        String contactNote = !ctx.email().isBlank() ? " Our team will follow up at " + ctx.email() + "." : "";
        if (customerNotificationService != null) {
            customerNotificationService.notifyCustomerOnAgentUpdate(
                    ctx.organization().getTenantKey(),
                    ticket,
                    ctx.organization().getName() + " Support",
                    "Ticket " + ticket.getTicketNumber() + " created for \"" + ticket.getSubject() + "\".",
                    "TICKET_CREATED");
        }
        ConversationMessageEntity sysMsg = messageRepository.save(ConversationMessageEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(conv.getId())
                .senderType("SYSTEM")
                .senderName("Support Hub")
                .channelType(CHANNEL_WEB_CHAT)
                .content("Support ticket " + ticket.getTicketNumber() + " created (" + ticket.getCategoryCode()
                        + " · " + ticket.getPriority() + " priority): \"" + ticket.getSubject() + "\"." + contactNote)
                .build());

        WidgetMessageDto sysDto = toMessageDto(sysMsg, List.of());
        WidgetTicketSummaryDto ticketDto = toTicketDto(ticket);
        WidgetConversationSummaryDto convDto = toSummaryDto(ctx, conv, ticket);

        Runnable broadcast = () -> {
            Map<String, Object> msgEvent = new HashMap<>();
            msgEvent.put("type", "MESSAGE");
            msgEvent.put("message", sysDto);
            messagingTemplate.convertAndSend("/topic/support/conversations/" + conv.getId(), msgEvent);

            Map<String, Object> ticketEvent = new HashMap<>();
            ticketEvent.put("type", "TICKET_CREATED");
            ticketEvent.put("ticket", ticketDto);
            messagingTemplate.convertAndSend("/topic/support/conversations/" + conv.getId(), ticketEvent);
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcast.run();
                }
            });
        } else {
            broadcast.run();
        }

        return WidgetCreateTicketResponseDto.builder()
                .ticket(ticketDto)
                .conversation(convDto)
                .systemMessage(sysDto)
                .build();
    }

    @Transactional
    public WidgetHandoffResponseDto requestHumanHandoff(
            SupportWidgetCustomerContext ctx,
            UUID conversationId,
            RequestHumanHandoffRequest req) {
        ConversationEntity conv = requireOwnedConversation(ctx.customerId(), conversationId);
        String reason = (req != null && req.getReason() != null && !req.getReason().isBlank())
                ? req.getReason().trim()
                : "Customer requested live human specialist from chat widget";

        List<TicketEntity> existingTickets = ticketRepository.findByConversationIdInOrderByCreatedAtDesc(List.of(conversationId));
        TicketEntity ticket = existingTickets.isEmpty() ? null : existingTickets.get(0);
        if (ticket == null) {
            String subject = (conv.getTitle() != null && !conv.getTitle().isBlank() && !"New Support Chat".equals(conv.getTitle()))
                    ? conv.getTitle()
                    : "Live Specialist Assistance Request";
            ticket = ticketManagementService.createInteractionTicket(
                    ctx.customerId(),
                    conv.getId(),
                    CHANNEL_WEB_CHAT,
                    "HIGH",
                    "OPEN",
                    subject,
                    "GENERAL");
            String summary = buildTranscriptSummary(conv.getId());
            if (!summary.isBlank()) {
                ticket.setResolutionSummary(summary);
                ticket = ticketRepository.save(ticket);
            }
            copyConversationAttachmentsToTicket(conv.getId(), ticket.getId(), ctx);
        }

        String transcriptSummary = buildTranscriptSummary(conv.getId());
        var ownership = ownershipService.requestHumanHandoff(
                conversationId,
                reason,
                transcriptSummary.isBlank() ? null : transcriptSummary,
                ticket != null ? ticket.getCategoryCode() : "GENERAL",
                ticket != null ? ticket.getPriority() : "HIGH",
                null);

        int waitMinutes = Math.max(1, ownership.getEstimatedWaitMinutes());
        String notice = waitMinutes <= 1
                ? "Connecting you with a human support specialist now. They can review our conversation history and will reply shortly."
                : "You've been connected to our human specialist queue (Ticket " + ticket.getTicketNumber()
                + "). Estimated wait time is ~" + waitMinutes + " minutes — a specialist will join shortly.";

        ConversationMessageEntity sysMsg = messageRepository.save(ConversationMessageEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(conv.getId())
                .senderType("SYSTEM")
                .senderName("Support Hub")
                .channelType(CHANNEL_WEB_CHAT)
                .content(notice)
                .build());

        WidgetMessageDto sysDto = toMessageDto(sysMsg, List.of());
        WidgetTicketSummaryDto ticketDto = toTicketDto(ticket);

        Runnable broadcast = () -> {
            Map<String, Object> msgEvent = new HashMap<>();
            msgEvent.put("type", "MESSAGE");
            msgEvent.put("message", sysDto);
            messagingTemplate.convertAndSend("/topic/support/conversations/" + conv.getId(), msgEvent);

            Map<String, Object> ticketEvent = new HashMap<>();
            ticketEvent.put("type", "TICKET_CREATED");
            ticketEvent.put("ticket", ticketDto);
            messagingTemplate.convertAndSend("/topic/support/conversations/" + conv.getId(), ticketEvent);
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcast.run();
                }
            });
        } else {
            broadcast.run();
        }

        return WidgetHandoffResponseDto.builder()
                .conversationId(conv.getId())
                .ownershipState(ownership.getOwnershipState())
                .activeAgentName(ownership.getActiveAgentName())
                .estimatedWaitMinutes(waitMinutes)
                .ticket(ticketDto)
                .systemMessage(sysDto)
                .build();
    }

    @Transactional(readOnly = true)
    public List<WidgetTicketSummaryDto> getTicketsForConversation(SupportWidgetCustomerContext ctx, UUID conversationId) {
        requireOwnedConversation(ctx.customerId(), conversationId);
        return ticketRepository.findByConversationIdInOrderByCreatedAtDesc(List.of(conversationId))
                .stream()
                .map(this::toTicketDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public ConversationEntity requireOwnedConversation(UUID customerId, UUID conversationId) {
        return conversationRepository.findByIdAndCustomerId(conversationId, customerId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
    }

    private List<WidgetMessageDto> loadMessagesWithAttachments(UUID conversationId) {
        List<ConversationMessageEntity> entities = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
        if (entities.isEmpty()) {
            return List.of();
        }
        List<UUID> msgIds = entities.stream().map(ConversationMessageEntity::getId).toList();
        Map<UUID, List<WidgetAttachmentDto>> byMessage = attachmentRepository
                .findByMessageIdInOrderByCreatedAtAsc(msgIds)
                .stream()
                .collect(Collectors.groupingBy(
                        ConversationAttachmentEntity::getMessageId,
                        Collectors.mapping(attachmentService::toDto, Collectors.toList())
                ));
        return entities.stream()
                .map(m -> toMessageDto(m, byMessage.getOrDefault(m.getId(), List.of())))
                .toList();
    }

    private void copyConversationAttachmentsToTicket(
            UUID conversationId,
            UUID ticketId,
            SupportWidgetCustomerContext ctx) {
        List<ConversationAttachmentEntity> convAttachments = attachmentRepository
                .findByConversationIdOrderByCreatedAtAsc(conversationId);
        for (ConversationAttachmentEntity att : convAttachments) {
            ticketAttachmentRepository.save(TicketAttachmentEntity.builder()
                    .id(UUID.randomUUID())
                    .ticketId(ticketId)
                    .fileName(att.getOriginalFilename())
                    .contentType(att.getContentType())
                    .mediaKind(Boolean.TRUE.equals(att.getIsImage()) ? "IMAGE" : "DOCUMENT")
                    .fileSizeBytes(att.getFileSize())
                    .storageKey("widget-conv/" + conversationId + "/" + att.getId())
                    .dataBase64(att.getDataBase64())
                    .uploadedById(ctx.customerId().toString())
                    .uploadedByName(ctx.name())
                    .build());
        }
    }

    private String buildTranscriptSummary(UUID conversationId) {
        return messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                .limit(12)
                .map(m -> "[" + m.getSenderType() + "] " + m.getContent())
                .collect(Collectors.joining("\n"));
    }

    private WidgetConversationSummaryDto toSummaryDto(
            SupportWidgetCustomerContext ctx,
            ConversationEntity conv,
            TicketEntity ticket) {
        return WidgetConversationSummaryDto.builder()
                .id(conv.getId())
                .tenantId(ctx.rawTenantId())
                .customerId(conv.getCustomerId())
                .customerName(ctx.name())
                .customerEmail(ctx.email())
                .title(conv.getTitle() != null ? conv.getTitle() : (conv.getSummary() != null ? conv.getSummary() : "Support Chat"))
                .status(conv.getStatus())
                .ticketId(ticket != null ? ticket.getId() : null)
                .ticketNumber(ticket != null ? ticket.getTicketNumber() : null)
                .lastMessagePreview(conv.getLastMessagePreview() != null ? conv.getLastMessagePreview() : conv.getSummary())
                .createdAt(conv.getCreatedAt() != null ? conv.getCreatedAt().toString() : null)
                .updatedAt(conv.getUpdatedAt() != null ? conv.getUpdatedAt().toString() : null)
                .build();
    }

    private WidgetConversationDetailDto buildConversationDetailDto(
            SupportWidgetCustomerContext ctx,
            ConversationEntity conv,
            List<WidgetMessageDto> messages,
            List<WidgetTicketSummaryDto> tickets,
            WidgetTicketSummaryDto latestTicket) {
        String activeAgentName = null;
        try {
            var ownership = ownershipService.getOrInitializeOwnership(conv.getId());
            activeAgentName = ownership.getActiveAgentName();
        } catch (Exception ignored) {
        }
        return WidgetConversationDetailDto.builder()
                .id(conv.getId())
                .tenantId(ctx.rawTenantId())
                .customerId(conv.getCustomerId())
                .customerName(ctx.name())
                .customerEmail(ctx.email())
                .title(conv.getTitle() != null ? conv.getTitle() : (conv.getSummary() != null ? conv.getSummary() : "Support Chat"))
                .status(conv.getStatus())
                .ownershipState(conv.getOwnershipState())
                .activeAgentName(activeAgentName)
                .ticketId(latestTicket != null ? latestTicket.getId() : null)
                .ticketNumber(latestTicket != null ? latestTicket.getTicketNumber() : null)
                .lastMessagePreview(conv.getLastMessagePreview() != null ? conv.getLastMessagePreview() : conv.getSummary())
                .createdAt(conv.getCreatedAt() != null ? conv.getCreatedAt().toString() : null)
                .updatedAt(conv.getUpdatedAt() != null ? conv.getUpdatedAt().toString() : null)
                .messages(messages)
                .tickets(tickets)
                .build();
    }

    @SuppressWarnings("unchecked")
    private WidgetMessageDto toMessageDto(ConversationMessageEntity msg, List<WidgetAttachmentDto> attachments) {
        Map<String, Object> actionPrompt = null;
        List<Map<String, Object>> sources = null;
        Double confidenceScore = null;
        if (msg.getMetadataJson() != null && !msg.getMetadataJson().isBlank()) {
            try {
                JsonNode root = METADATA_MAPPER.readTree(msg.getMetadataJson());
                if (root.has("actionPrompt") && root.get("actionPrompt").isObject()) {
                    actionPrompt = METADATA_MAPPER.convertValue(root.get("actionPrompt"), Map.class);
                }
                if (root.has("sources") && root.get("sources").isArray()) {
                    sources = METADATA_MAPPER.convertValue(root.get("sources"), List.class);
                }
                if (root.has("confidenceScore") && root.get("confidenceScore").isNumber()) {
                    confidenceScore = root.get("confidenceScore").asDouble();
                }
            } catch (Exception ignored) {}
        }
        return WidgetMessageDto.builder()
                .id(msg.getId())
                .conversationId(msg.getConversationId())
                .senderType(msg.getSenderType())
                .senderName(msg.getSenderName())
                .content("(Attachment)".equals(msg.getContent()) && !attachments.isEmpty() ? "" : msg.getContent())
                .attachments(attachments)
                .actionPrompt(actionPrompt)
                .sources(sources)
                .confidenceScore(confidenceScore)
                .createdAt(msg.getCreatedAt() != null ? msg.getCreatedAt().toString() : null)
                .build();
    }

    private WidgetTicketSummaryDto toTicketDto(TicketEntity ticket) {
        return WidgetTicketSummaryDto.builder()
                .id(ticket.getId())
                .ticketNumber(ticket.getTicketNumber())
                .subject(ticket.getSubject())
                .category(ticket.getCategoryCode())
                .priority(ticket.getPriority())
                .status(ticket.getStatus())
                .createdAt(ticket.getCreatedAt() != null ? ticket.getCreatedAt().toString() : null)
                .build();
    }

    private String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "there";
        }
        return fullName.trim().split("\\s+")[0];
    }
}
