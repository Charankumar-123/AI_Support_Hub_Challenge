package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketAssignmentEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface TicketAssignmentRepository extends JpaRepository<TicketAssignmentEntity, UUID> {
    List<TicketAssignmentEntity> findByTicketIdOrderByAssignedAtDesc(UUID ticketId);
    Page<TicketAssignmentEntity> findByTicketIdOrderByAssignedAtDesc(UUID ticketId, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE TicketAssignmentEntity ta
            SET ta.active = false,
                ta.unassignedAt = :now
            WHERE ta.ticketId = :ticketId
              AND ta.active = true
            """)
    int deactivateActiveForTicket(@Param("ticketId") UUID ticketId, @Param("now") Instant now);
}
