package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.ProcessedWebhookEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ProcessedWebhookEventRepository extends JpaRepository<ProcessedWebhookEventEntity, UUID> {
    boolean existsByEventId(String eventId);
}
