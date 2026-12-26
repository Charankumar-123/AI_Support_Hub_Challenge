package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<TicketEntity, UUID> {
    Optional<TicketEntity> findFirstByConversationIdOrderByCreatedAtDesc(UUID conversationId);
    Optional<TicketEntity> findByTicketNumberIgnoreCase(String ticketNumber);
    Optional<TicketEntity> findByCustomerIdAndTicketNumberIgnoreCase(UUID customerId, String ticketNumber);
    Optional<TicketEntity> findByExternalThreadIdIgnoreCase(String externalThreadId);
    Optional<TicketEntity> findFirstByCustomerIdAndStatusInOrderByUpdatedAtDesc(UUID customerId, Collection<String> statuses);
    List<TicketEntity> findByConversationIdInOrderByCreatedAtDesc(Collection<UUID> conversationIds);
    List<TicketEntity> findByIdIn(Collection<UUID> ids);
    Page<TicketEntity> findByCustomerIdOrderByCreatedAtDesc(UUID customerId, Pageable pageable);
    Page<TicketEntity> findAllByOrderByUpdatedAtDesc(Pageable pageable);
    Page<TicketEntity> findByStatusOrderByUpdatedAtDesc(String status, Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdOrderByUpdatedAtDesc(UUID assignedAgentId, Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdAndStatusOrderByUpdatedAtDesc(UUID assignedAgentId, String status, Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdIsNullOrderByUpdatedAtDesc(Pageable pageable);
    Page<TicketEntity> findByAssignedAgentIdIsNullAndStatusOrderByUpdatedAtDesc(String status, Pageable pageable);

    @Query("""
            SELECT t FROM TicketEntity t
            WHERE (:queueMode = 'ALL'
                   OR (:queueMode = 'MINE' AND t.assignedAgentId = :mineAgentId)
                   OR (:queueMode = 'UNASSIGNED' AND t.assignedAgentId IS NULL)
                   OR (:queueMode = 'MINE_OR_UNASSIGNED' AND (t.assignedAgentId = :mineAgentId OR t.assignedAgentId IS NULL)))
              AND (:status = '' OR UPPER(t.status) = :status)
              AND (:priority = '' OR UPPER(t.priority) = :priority)
              AND (:categoryCode = '' OR UPPER(t.categoryCode) = :categoryCode)
              AND (:searchPattern = '' OR LOWER(t.ticketNumber) LIKE :searchPattern OR LOWER(t.subject) LIKE :searchPattern)
            ORDER BY t.updatedAt DESC
            """)
    Page<TicketEntity> searchTickets(
            @Param("queueMode") String queueMode,
            @Param("mineAgentId") UUID mineAgentId,
            @Param("status") String status,
            @Param("priority") String priority,
            @Param("categoryCode") String categoryCode,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);

    @Query("""
            SELECT CASE WHEN COUNT(t) > 0 THEN true ELSE false END
            FROM TicketEntity t
            WHERE t.customerId = :customerId
              AND (t.assignedAgentId = :agentId OR t.assignedAgentId IS NULL)
            """)
    boolean existsAccessibleTicketForAgent(
            @Param("customerId") UUID customerId,
            @Param("agentId") UUID agentId);

    boolean existsByCustomerId(UUID customerId);

    long countBySupportTeamIdAndStatusNotIn(UUID supportTeamId, Collection<String> statuses);

    List<TicketEntity> findTop100ByStatusNotInOrderByCreatedAtAsc(Collection<String> statuses);

    @Query("""
            SELECT t.assignedAgentId, COUNT(t) FROM TicketEntity t
            WHERE t.assignedAgentId IN :agentIds AND UPPER(t.status) NOT IN ('RESOLVED', 'CLOSED')
            GROUP BY t.assignedAgentId
            """)
    List<Object[]> countActiveByAssignedAgentIdIn(@Param("agentIds") Collection<UUID> agentIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE TicketEntity t
            SET t.assignedAgentId = :agentId,
                t.supportTeamId = COALESCE(:teamId, t.supportTeamId),
                t.status = :status,
                t.assignmentMethod = :method,
                t.assignedAt = :now,
                t.firstAssignedAt = COALESCE(t.firstAssignedAt, :now),
                t.updatedAt = :now,
                t.version = t.version + 1
            WHERE t.id = :ticketId
              AND t.assignedAgentId IS NULL
              AND UPPER(t.status) NOT IN ('RESOLVED', 'CLOSED')
            """)
    int claimUnassignedTicket(
            @Param("ticketId") UUID ticketId,
            @Param("agentId") UUID agentId,
            @Param("teamId") UUID teamId,
            @Param("status") String status,
            @Param("method") String method,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE TicketEntity t
            SET t.assignedAgentId = :agentId,
                t.supportTeamId = COALESCE(:teamId, t.supportTeamId),
                t.status = :status,
                t.assignmentMethod = :method,
                t.assignedAt = :now,
                t.firstAssignedAt = COALESCE(t.firstAssignedAt, :now),
                t.updatedAt = :now,
                t.version = t.version + 1
            WHERE t.id = :ticketId
              AND t.version = :expectedVersion
              AND UPPER(t.status) NOT IN ('RESOLVED', 'CLOSED')
            """)
    int atomicAssignWithVersion(
            @Param("ticketId") UUID ticketId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("agentId") UUID agentId,
            @Param("teamId") UUID teamId,
            @Param("status") String status,
            @Param("method") String method,
            @Param("now") Instant now);
}
