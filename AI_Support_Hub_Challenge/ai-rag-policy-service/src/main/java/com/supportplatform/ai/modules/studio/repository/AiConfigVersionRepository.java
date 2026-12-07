package com.supportplatform.ai.modules.studio.repository;

import com.supportplatform.ai.modules.studio.entity.AiConfigVersionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiConfigVersionRepository extends JpaRepository<AiConfigVersionEntity, UUID> {
    List<AiConfigVersionEntity> findByAiAgentIdOrderByVersionNumberDesc(UUID aiAgentId);
    Optional<AiConfigVersionEntity> findByAiAgentIdAndVersionNumber(UUID aiAgentId, Integer versionNumber);
    Optional<AiConfigVersionEntity> findTopByAiAgentIdOrderByVersionNumberDesc(UUID aiAgentId);
}
