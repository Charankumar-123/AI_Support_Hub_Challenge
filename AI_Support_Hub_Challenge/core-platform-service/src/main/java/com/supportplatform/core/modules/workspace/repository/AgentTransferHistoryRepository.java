package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.AgentTransferHistoryEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AgentTransferHistoryRepository extends JpaRepository<AgentTransferHistoryEntity, UUID> {
    List<AgentTransferHistoryEntity> findByConversationIdOrderByCreatedAtDesc(UUID conversationId);
    Page<AgentTransferHistoryEntity> findByConversationIdOrderByCreatedAtDesc(UUID conversationId, Pageable pageable);
    List<AgentTransferHistoryEntity> findByTicketIdOrderByCreatedAtDesc(UUID ticketId);
}
