package com.supportplatform.ai.modules.studio.repository;

import com.supportplatform.ai.modules.studio.entity.AiAgentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AiAgentRepository extends JpaRepository<AiAgentEntity, UUID> {
    List<AiAgentEntity> findAllByOrderByCreatedAtAsc();
}
