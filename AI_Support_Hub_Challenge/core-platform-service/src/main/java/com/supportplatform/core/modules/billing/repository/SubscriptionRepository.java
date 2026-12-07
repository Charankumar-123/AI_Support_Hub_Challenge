package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<SubscriptionEntity, UUID> {
    Optional<SubscriptionEntity> findByOrganizationId(UUID organizationId);
    List<SubscriptionEntity> findByOrganizationIdIn(Collection<UUID> organizationIds);
}
