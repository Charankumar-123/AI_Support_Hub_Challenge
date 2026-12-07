package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ConversationToolCallRepository extends JpaRepository<ConversationToolCallEntity, UUID> {
    List<ConversationToolCallEntity> findByConversationIdOrderByCreatedAtAsc(UUID conversationId);
    long countByConversationId(UUID conversationId);

    @Query("SELECT t.conversationId, COUNT(t) FROM ConversationToolCallEntity t WHERE t.conversationId IN :conversationIds GROUP BY t.conversationId")
    List<Object[]> countByConversationIdIn(@Param("conversationIds") Collection<UUID> conversationIds);
}
