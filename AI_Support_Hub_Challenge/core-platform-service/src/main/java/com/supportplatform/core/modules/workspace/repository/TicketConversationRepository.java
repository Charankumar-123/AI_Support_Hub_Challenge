package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketConversationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketConversationRepository extends JpaRepository<TicketConversationEntity, UUID> {
    List<TicketConversationEntity> findByTicketIdOrderByCreatedAtAsc(UUID ticketId);
    List<TicketConversationEntity> findByConversationIdOrderByCreatedAtAsc(UUID conversationId);
    Optional<TicketConversationEntity> findByTicketIdAndConversationId(UUID ticketId, UUID conversationId);
}
