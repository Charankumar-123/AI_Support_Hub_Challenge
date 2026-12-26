package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketLinkEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketLinkRepository extends JpaRepository<TicketLinkEntity, UUID> {
    List<TicketLinkEntity> findBySourceTicketIdOrTargetTicketIdOrderByCreatedAtDesc(UUID sourceTicketId, UUID targetTicketId);
    Optional<TicketLinkEntity> findBySourceTicketIdAndTargetTicketIdAndLinkType(UUID sourceTicketId, UUID targetTicketId, String linkType);
}
