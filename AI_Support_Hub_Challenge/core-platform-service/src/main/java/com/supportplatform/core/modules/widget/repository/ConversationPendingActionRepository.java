package com.supportplatform.core.modules.widget.repository;

import com.supportplatform.core.modules.widget.entity.ConversationPendingActionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface ConversationPendingActionRepository extends JpaRepository<ConversationPendingActionEntity, UUID> {

    Optional<ConversationPendingActionEntity> findTopByConversationIdAndStatusInOrderByUpdatedAtDesc(
            UUID conversationId,
            Collection<String> statuses);
}
