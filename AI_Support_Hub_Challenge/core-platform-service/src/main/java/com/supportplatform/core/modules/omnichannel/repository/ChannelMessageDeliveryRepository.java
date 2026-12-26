package com.supportplatform.core.modules.omnichannel.repository;

import com.supportplatform.core.modules.omnichannel.entity.ChannelMessageDeliveryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelMessageDeliveryRepository extends JpaRepository<ChannelMessageDeliveryEntity, UUID> {
    Optional<ChannelMessageDeliveryEntity> findFirstByProviderMessageIdOrderByCreatedAtDesc(String providerMessageId);
    List<ChannelMessageDeliveryEntity> findByConversationIdOrderByCreatedAtDesc(UUID conversationId);
}
