package com.supportplatform.integration.modules.studio.repository;

import com.supportplatform.integration.modules.studio.entity.ConnectorEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ConnectorRepository extends JpaRepository<ConnectorEntity, UUID> {
    List<ConnectorEntity> findAllByOrderByCreatedAtDesc();
}
