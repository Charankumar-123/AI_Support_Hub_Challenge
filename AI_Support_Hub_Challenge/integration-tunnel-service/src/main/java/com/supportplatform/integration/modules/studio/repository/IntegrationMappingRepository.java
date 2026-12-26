package com.supportplatform.integration.modules.studio.repository;

import com.supportplatform.integration.modules.studio.entity.IntegrationMappingEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegrationMappingRepository extends JpaRepository<IntegrationMappingEntity, UUID> {
    List<IntegrationMappingEntity> findByIntegrationIdOrderByCreatedAtDesc(UUID integrationId);
    Optional<IntegrationMappingEntity> findFirstByToolNameIgnoreCaseOrderByCreatedAtDesc(String toolName);
    long countByIntegrationId(UUID integrationId);
}
