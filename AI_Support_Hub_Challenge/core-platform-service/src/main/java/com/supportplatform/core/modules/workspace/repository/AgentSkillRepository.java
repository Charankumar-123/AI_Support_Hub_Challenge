package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.AgentSkillEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AgentSkillRepository extends JpaRepository<AgentSkillEntity, UUID> {
    List<AgentSkillEntity> findByUserIdOrderByPrimarySkillDescProficiencyLevelDesc(UUID userId);
    List<AgentSkillEntity> findByUserIdIn(Collection<UUID> userIds);
    void deleteByUserId(UUID userId);
}
