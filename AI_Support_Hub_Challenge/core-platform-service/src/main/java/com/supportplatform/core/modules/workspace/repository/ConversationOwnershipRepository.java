package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.ConversationOwnershipEntity;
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

public interface ConversationOwnershipRepository extends JpaRepository<ConversationOwnershipEntity, UUID> {
    Optional<ConversationOwnershipEntity> findByConversationId(UUID conversationId);
    List<ConversationOwnershipEntity> findByConversationIdIn(Collection<UUID> conversationIds);
    Page<ConversationOwnershipEntity> findByOwnershipStateOrderByQueuedAtAsc(String ownershipState, Pageable pageable);
    Page<ConversationOwnershipEntity> findByOwnershipStateInOrderByUpdatedAtDesc(Collection<String> ownershipStates, Pageable pageable);
    long countByOwnershipState(String ownershipState);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ConversationOwnershipEntity co
            SET co.ownershipState = 'HUMAN_REQUESTED',
                co.escalationReason = :reason,
                co.aiSummary = COALESCE(:aiSummary, co.aiSummary),
                co.queuedAt = COALESCE(co.queuedAt, :now),
                co.stateSequence = co.stateSequence + 1,
                co.updatedAt = :now,
                co.version = co.version + 1
            WHERE co.conversationId = :conversationId
              AND co.ownershipState = 'AI_ACTIVE'
              AND co.version = :expectedVersion
            """)
    int atomicRequestHuman(
            @Param("conversationId") UUID conversationId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("reason") String reason,
            @Param("aiSummary") String aiSummary,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ConversationOwnershipEntity co
            SET co.ownershipState = 'HUMAN_ACTIVE',
                co.previousAgentId = co.activeAgentId,
                co.activeAgentId = :agentId,
                co.takenOverAt = :now,
                co.queueWaitSeconds = :queueWaitSeconds,
                co.aiSummary = COALESCE(:aiSummary, co.aiSummary),
                co.stateSequence = co.stateSequence + 1,
                co.updatedAt = :now,
                co.version = co.version + 1
            WHERE co.conversationId = :conversationId
              AND co.ownershipState IN ('AI_ACTIVE', 'HUMAN_REQUESTED')
              AND co.version = :expectedVersion
            """)
    int atomicTakeOver(
            @Param("conversationId") UUID conversationId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("agentId") UUID agentId,
            @Param("queueWaitSeconds") long queueWaitSeconds,
            @Param("aiSummary") String aiSummary,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ConversationOwnershipEntity co
            SET co.previousAgentId = co.activeAgentId,
                co.activeAgentId = :targetAgentId,
                co.takenOverAt = :now,
                co.stateSequence = co.stateSequence + 1,
                co.updatedAt = :now,
                co.version = co.version + 1
            WHERE co.conversationId = :conversationId
              AND co.ownershipState = 'HUMAN_ACTIVE'
              AND co.version = :expectedVersion
            """)
    int atomicTransfer(
            @Param("conversationId") UUID conversationId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("targetAgentId") UUID targetAgentId,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ConversationOwnershipEntity co
            SET co.ownershipState = 'AI_ACTIVE',
                co.previousAgentId = co.activeAgentId,
                co.activeAgentId = NULL,
                co.releasedAt = :now,
                co.stateSequence = co.stateSequence + 1,
                co.updatedAt = :now,
                co.version = co.version + 1
            WHERE co.conversationId = :conversationId
              AND co.ownershipState IN ('HUMAN_ACTIVE', 'HUMAN_REQUESTED')
              AND co.version = :expectedVersion
            """)
    int atomicReleaseToAi(
            @Param("conversationId") UUID conversationId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ConversationOwnershipEntity co
            SET co.ownershipState = 'COMPLETED',
                co.completedAt = :now,
                co.stateSequence = co.stateSequence + 1,
                co.updatedAt = :now,
                co.version = co.version + 1
            WHERE co.conversationId = :conversationId
              AND co.ownershipState <> 'COMPLETED'
              AND co.version = :expectedVersion
            """)
    int atomicComplete(
            @Param("conversationId") UUID conversationId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("now") Instant now);
}
