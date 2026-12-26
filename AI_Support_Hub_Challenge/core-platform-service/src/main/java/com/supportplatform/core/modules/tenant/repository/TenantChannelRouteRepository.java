package com.supportplatform.core.modules.tenant.repository;

import com.supportplatform.core.modules.tenant.entity.TenantChannelRouteEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantChannelRouteRepository extends JpaRepository<TenantChannelRouteEntity, UUID> {
    Optional<TenantChannelRouteEntity> findByChannelTypeAndRoutingKeyAndIsActiveTrue(String channelType, String routingKey);
    Optional<TenantChannelRouteEntity> findByChannelTypeAndRoutingKey(String channelType, String routingKey);
    List<TenantChannelRouteEntity> findByOrganizationIdAndChannelType(UUID organizationId, String channelType);
}
