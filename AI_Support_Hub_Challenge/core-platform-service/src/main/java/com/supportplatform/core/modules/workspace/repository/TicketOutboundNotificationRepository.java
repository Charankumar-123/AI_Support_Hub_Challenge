package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketOutboundNotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TicketOutboundNotificationRepository extends JpaRepository<TicketOutboundNotificationEntity, UUID> {
    List<TicketOutboundNotificationEntity> findByTicketIdOrderByCreatedAtDesc(UUID ticketId);
}
