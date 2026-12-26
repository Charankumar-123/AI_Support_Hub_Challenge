package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.AgentProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentProfileRepository extends JpaRepository<AgentProfileEntity, UUID> {
    Optional<AgentProfileEntity> findByUserId(UUID userId);
    List<AgentProfileEntity> findByUserIdIn(Collection<UUID> userIds);
}
