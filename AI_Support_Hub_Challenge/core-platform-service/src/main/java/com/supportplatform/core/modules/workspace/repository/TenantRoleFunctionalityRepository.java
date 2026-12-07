package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TenantRoleFunctionalityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TenantRoleFunctionalityRepository
        extends JpaRepository<TenantRoleFunctionalityEntity, TenantRoleFunctionalityEntity.RoleFuncId> {
    List<TenantRoleFunctionalityEntity> findByRoleCodeOrderByFunctionalityCodeAsc(String roleCode);
}
