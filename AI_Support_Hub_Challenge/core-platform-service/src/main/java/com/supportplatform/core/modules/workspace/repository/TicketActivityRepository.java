package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketActivityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TicketActivityRepository extends JpaRepository<TicketActivityEntity, UUID> {
    List<TicketActivityEntity> findByTicketIdOrderByCreatedAtAsc(UUID ticketId);
}
