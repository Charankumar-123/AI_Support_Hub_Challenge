package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.SlaPolicyEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SlaPolicyRepository extends JpaRepository<SlaPolicyEntity, UUID> {
    List<SlaPolicyEntity> findAllByOrderByFirstResponseMinutesAsc();
    Optional<SlaPolicyEntity> findByPriorityIgnoreCase(String priority);
}
