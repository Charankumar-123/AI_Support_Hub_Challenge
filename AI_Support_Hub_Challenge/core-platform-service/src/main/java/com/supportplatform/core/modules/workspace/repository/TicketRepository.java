package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<TicketEntity, UUID> {
    Optional<TicketEntity> findFirstByConversationIdOrderByCreatedAtDesc(UUID conversationId);
    List<TicketEntity> findByConversationIdInOrderByCreatedAtDesc(Collection<UUID> conversationIds);
    Page<TicketEntity> findAllByOrderByUpdatedAtDesc(Pageable pageable);
    Page<TicketEntity> findByStatusOrderByUpdatedAtDesc(String status, Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdOrderByUpdatedAtDesc(UUID assignedAgentId, Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdAndStatusOrderByUpdatedAtDesc(UUID assignedAgentId, String status, Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdIsNullOrderByUpdatedAtDesc(Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdIsNullAndStatusOrderByUpdatedAtDesc(String status, Pageable pageable);
}
