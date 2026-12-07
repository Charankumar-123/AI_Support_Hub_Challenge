package com.supportplatform.ai.modules.studio.repository;

import com.supportplatform.ai.modules.studio.entity.ToolExecutionEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ToolExecutionRepository extends JpaRepository<ToolExecutionEntity, UUID> {
    List<ToolExecutionEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
