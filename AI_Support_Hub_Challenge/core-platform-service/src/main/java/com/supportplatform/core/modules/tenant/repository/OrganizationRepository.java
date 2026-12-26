package com.supportplatform.core.modules.tenant.repository;

import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationRepository extends JpaRepository<OrganizationEntity, UUID> {
    Optional<OrganizationEntity> findByTenantKey(String tenantKey);
    Optional<OrganizationEntity> findByTenantSchema(String tenantSchema);
    boolean existsByTenantKey(String tenantKey);
    long countByStatusIgnoreCase(String status);
    Page<OrganizationEntity> findByStatusIgnoreCase(String status, Pageable pageable);
}
