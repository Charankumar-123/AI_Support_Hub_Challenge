package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TenantUserFunctionalityOverrideEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TenantUserFunctionalityOverrideRepository
        extends JpaRepository<TenantUserFunctionalityOverrideEntity, UUID> {
    List<TenantUserFunctionalityOverrideEntity> findByUserId(UUID userId);
    long countByUserId(UUID userId);
    void deleteByUserId(UUID userId);
}
