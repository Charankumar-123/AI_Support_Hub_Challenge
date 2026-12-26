package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.AgentWorkloadEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentWorkloadRepository extends JpaRepository<AgentWorkloadEntity, UUID> {
    Optional<AgentWorkloadEntity> findByUserId(UUID userId);
    List<AgentWorkloadEntity> findByUserIdIn(Collection<UUID> userIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AgentWorkloadEntity w
            SET w.activeTicketCount = w.activeTicketCount + 1,
                w.lastAssignedAt = :now,
                w.roundRobinSeq = w.roundRobinSeq + 1,
                w.updatedAt = :now,
                w.version = w.version + 1
            WHERE w.userId = :userId
              AND w.activeTicketCount < :maxTickets
            """)
    int incrementTicketLoadIfUnderLimit(
            @Param("userId") UUID userId,
            @Param("maxTickets") int maxTickets,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AgentWorkloadEntity w
            SET w.activeTicketCount = CASE WHEN w.activeTicketCount > 0 THEN w.activeTicketCount - 1 ELSE 0 END,
                w.updatedAt = :now,
                w.version = w.version + 1
            WHERE w.userId = :userId
            """)
    int decrementTicketLoad(@Param("userId") UUID userId, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AgentWorkloadEntity w
            SET w.activeConversationCount = w.activeConversationCount + 1,
                w.lastAssignedAt = :now,
                w.roundRobinSeq = w.roundRobinSeq + 1,
                w.updatedAt = :now,
                w.version = w.version + 1
            WHERE w.userId = :userId
              AND w.activeConversationCount < :maxConversations
            """)
    int incrementConversationLoadIfUnderLimit(
            @Param("userId") UUID userId,
            @Param("maxConversations") int maxConversations,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AgentWorkloadEntity w
            SET w.activeConversationCount = CASE WHEN w.activeConversationCount > 0 THEN w.activeConversationCount - 1 ELSE 0 END,
                w.updatedAt = :now,
                w.version = w.version + 1
            WHERE w.userId = :userId
            """)
    int decrementConversationLoad(@Param("userId") UUID userId, @Param("now") Instant now);
}
