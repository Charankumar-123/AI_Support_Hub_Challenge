package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.AgentPresenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentPresenceRepository extends JpaRepository<AgentPresenceEntity, UUID> {
    Optional<AgentPresenceEntity> findByUserId(UUID userId);
    List<AgentPresenceEntity> findByUserIdIn(Collection<UUID> userIds);
}
