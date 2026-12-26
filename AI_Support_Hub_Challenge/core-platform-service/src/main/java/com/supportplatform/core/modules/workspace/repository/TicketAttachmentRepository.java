package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketAttachmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketAttachmentRepository extends JpaRepository<TicketAttachmentEntity, UUID> {
    List<TicketAttachmentEntity> findByTicketIdOrderByCreatedAtDesc(UUID ticketId);
    Optional<TicketAttachmentEntity> findByIdAndTicketId(UUID id, UUID ticketId);
}
