package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketStatusHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TicketStatusHistoryRepository extends JpaRepository<TicketStatusHistoryEntity, UUID> {
    List<TicketStatusHistoryEntity> findByTicketIdOrderByCreatedAtAsc(UUID ticketId);
}
