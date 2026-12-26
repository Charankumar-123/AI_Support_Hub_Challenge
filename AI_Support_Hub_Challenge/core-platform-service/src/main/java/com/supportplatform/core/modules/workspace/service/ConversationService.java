package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ConversationMessageDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.LinkedConversationItemDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.TicketConversationEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.TicketConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Decoupled interaction service managing conversation messages and N:M ticket-conversation links.
 */
@Service
@RequiredArgsConstructor
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository conversationMessageRepository;
    private final TicketConversationRepository ticketConversationRepository;
    private final TicketHistoryService historyService;

    @Transactional
    public void ensureLinked(
            UUID ticketId,
            UUID conversationId,
            String linkReason,
            AuthenticatedUserPrincipal actor) {
        if (ticketId == null || conversationId == null) {
            return;
        }
        if (ticketConversationRepository.findByTicketIdAndConversationId(ticketId, conversationId).isPresent()) {
            return;
        }
        ConversationEntity conv = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));
        String createdBy = actor != null && actor.getFullName() != null ? actor.getFullName() : "E-Desk System";
        String reason = (linkReason != null && !linkReason.isBlank()) ? linkReason.trim() : "FOLLOW_UP_INTERACTION";

        ticketConversationRepository.save(TicketConversationEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .conversationId(conv.getId())
                .linkReason(reason)
                .createdBy(createdBy)
                .build());

        if (actor != null) {
            historyService.recordActivity(
                    ticketId,
                    "CONVERSATION_LINKED",
                    actor,
                    "Linked " + conv.getChannelType() + " conversation (" + reason + ")",
                    "{\"conversationId\":\"" + conv.getId() + "\"}");
        }
    }

    @Transactional
    public void appendAgentReplyMessage(
            UUID conversationId,
            String agentId,
            String agentName,
            String channelType,
            String content) {
        if (conversationId == null || content == null || content.isBlank()) {
            return;
        }
        conversationMessageRepository.save(ConversationMessageEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(conversationId)
                .senderType("AGENT")
                .senderId(agentId)
                .senderName(agentName)
                .channelType(channelType != null && !channelType.isBlank() ? channelType : "WEB_TEXT_CHAT")
                .content(content.trim())
                .build());
    }

    @Transactional(readOnly = true)
    public List<LinkedConversationItemDto> listLinkedConversations(UUID ticketId, UUID primaryConversationId) {
        List<TicketConversationEntity> links = ticketConversationRepository.findByTicketIdOrderByCreatedAtAsc(ticketId);
        Set<UUID> convIds = new LinkedHashSet<>();
        for (TicketConversationEntity tc : links) {
            convIds.add(tc.getConversationId());
        }
        if (primaryConversationId != null) {
            convIds.add(primaryConversationId);
        }
        if (convIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, ConversationEntity> byId = conversationRepository.findAllById(convIds).stream()
                .collect(Collectors.toMap(ConversationEntity::getId, Function.identity()));

        List<LinkedConversationItemDto> items = new ArrayList<>();
        Set<UUID> added = new LinkedHashSet<>();
        for (TicketConversationEntity link : links) {
            ConversationEntity c = byId.get(link.getConversationId());
            if (c != null && added.add(c.getId())) {
                items.add(LinkedConversationItemDto.builder()
                        .conversationId(c.getId())
                        .channelType(c.getChannelType())
                        .status(c.getStatus())
                        .summary(c.getSummary())
                        .linkReason(link.getLinkReason())
                        .createdAtUtc(c.getCreatedAt() != null ? c.getCreatedAt().toString() : null)
                        .build());
            }
        }
        if (primaryConversationId != null && !added.contains(primaryConversationId)) {
            ConversationEntity primary = byId.get(primaryConversationId);
            if (primary != null) {
                items.add(LinkedConversationItemDto.builder()
                        .conversationId(primary.getId())
                        .channelType(primary.getChannelType())
                        .status(primary.getStatus())
                        .summary(primary.getSummary())
                        .linkReason("ORIGINATING_INTERACTION")
                        .createdAtUtc(primary.getCreatedAt() != null ? primary.getCreatedAt().toString() : null)
                        .build());
            }
        }
        return items;
    }

    @Transactional(readOnly = true)
    public List<ConversationMessageDto> listMergedMessages(UUID ticketId, UUID primaryConversationId) {
        Set<UUID> convIds = new LinkedHashSet<>();
        if (primaryConversationId != null) {
            convIds.add(primaryConversationId);
        }
        ticketConversationRepository.findByTicketIdOrderByCreatedAtAsc(ticketId)
                .forEach(tc -> convIds.add(tc.getConversationId()));
        if (convIds.isEmpty()) {
            return List.of();
        }
        return conversationMessageRepository.findByConversationIdInOrderByCreatedAtAsc(convIds).stream()
                .map(m -> ConversationMessageDto.builder()
                        .id(m.getId())
                        .senderType(m.getSenderType())
                        .senderName(m.getSenderName() != null ? m.getSenderName() : m.getSenderType())
                        .channelType(m.getChannelType())
                        .content(m.getContent())
                        .createdAtUtc(m.getCreatedAt() != null ? m.getCreatedAt().toString() : null)
                        .build())
                .toList();
    }
}
