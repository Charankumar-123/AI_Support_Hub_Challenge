package com.supportplatform.core.modules.widget.repository;

import com.supportplatform.core.modules.widget.entity.ConversationAttachmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ConversationAttachmentRepository extends JpaRepository<ConversationAttachmentEntity, UUID> {
    List<ConversationAttachmentEntity> findByMessageIdInOrderByCreatedAtAsc(Collection<UUID> messageIds);
    List<ConversationAttachmentEntity> findByConversationIdOrderByCreatedAtAsc(UUID conversationId);
    List<ConversationAttachmentEntity> findByIdInAndConversationIdAndCustomerId(
            Collection<UUID> ids, UUID conversationId, UUID customerId);
}
