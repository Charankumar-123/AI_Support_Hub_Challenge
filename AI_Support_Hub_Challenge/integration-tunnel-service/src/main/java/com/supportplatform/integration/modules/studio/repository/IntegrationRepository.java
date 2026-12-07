package com.supportplatform.integration.modules.studio.repository;

import com.supportplatform.integration.modules.studio.entity.IntegrationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegrationRepository extends JpaRepository<IntegrationEntity, UUID> {
    List<IntegrationEntity> findAllByOrderByCreatedAtDesc();
    Optional<IntegrationEntity> findFirstByOrderByCreatedAtAsc();
}
