package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.AgentAvailabilityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentAvailabilityRepository extends JpaRepository<AgentAvailabilityEntity, UUID> {
    Optional<AgentAvailabilityEntity> findByUserId(UUID userId);
    List<AgentAvailabilityEntity> findByUserIdIn(Collection<UUID> userIds);
    List<AgentAvailabilityEntity> findByStatus(String status);
}
