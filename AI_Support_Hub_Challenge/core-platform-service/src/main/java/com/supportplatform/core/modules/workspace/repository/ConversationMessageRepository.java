package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessageEntity, UUID> {
    List<ConversationMessageEntity> findByConversationIdOrderByCreatedAtAsc(UUID conversationId);
    List<ConversationMessageEntity> findByConversationIdInOrderByCreatedAtAsc(Collection<UUID> conversationIds);
    long countByConversationId(UUID conversationId);

    @Query("SELECT m.conversationId, COUNT(m) FROM ConversationMessageEntity m WHERE m.conversationId IN :conversationIds GROUP BY m.conversationId")
    List<Object[]> countByConversationIdIn(@Param("conversationIds") Collection<UUID> conversationIds);
}
