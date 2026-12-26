package com.supportplatform.core.modules.omnichannel.repository;

import com.supportplatform.core.modules.omnichannel.entity.OmnichannelWebhookEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface OmnichannelWebhookEventRepository extends JpaRepository<OmnichannelWebhookEventEntity, UUID> {
    boolean existsByChannelTypeAndExternalEventId(String channelType, String externalEventId);
}
