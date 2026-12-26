package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketCallbackRequestEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TicketCallbackRequestRepository extends JpaRepository<TicketCallbackRequestEntity, UUID> {
    List<TicketCallbackRequestEntity> findByTicketIdOrderByCreatedAtDesc(UUID ticketId);
}
