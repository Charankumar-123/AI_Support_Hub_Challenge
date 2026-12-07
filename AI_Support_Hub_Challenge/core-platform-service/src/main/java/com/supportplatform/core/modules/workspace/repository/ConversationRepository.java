package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ConversationRepository extends JpaRepository<ConversationEntity, UUID> {
    Page<ConversationEntity> findAllByOrderByUpdatedAtDesc(Pageable pageable);
    Page<ConversationEntity> findByChannelTypeOrderByUpdatedAtDesc(String channelType, Pageable pageable);
    Page<ConversationEntity> findByResolutionTypeOrderByUpdatedAtDesc(String resolutionType, Pageable pageable);
    Page<ConversationEntity> findByChannelTypeAndResolutionTypeOrderByUpdatedAtDesc(
            String channelType, String resolutionType, Pageable pageable);
}
