package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<ConversationEntity, UUID> {
    Optional<ConversationEntity> findFirstByCustomerIdAndChannelTypeOrderByCreatedAtDesc(UUID customerId, String channelType);
    Optional<ConversationEntity> findByIdAndCustomerId(UUID id, UUID customerId);
    Page<ConversationEntity> findByCustomerIdOrderByUpdatedAtDesc(UUID customerId, Pageable pageable);
    Page<ConversationEntity> findAllByOrderByUpdatedAtDesc(Pageable pageable);
    Page<ConversationEntity> findByChannelTypeOrderByUpdatedAtDesc(String channelType, Pageable pageable);
    Page<ConversationEntity> findByResolutionTypeOrderByUpdatedAtDesc(String resolutionType, Pageable pageable);
    Page<ConversationEntity> findByChannelTypeAndResolutionTypeOrderByUpdatedAtDesc(
            String channelType, String resolutionType, Pageable pageable);
}
