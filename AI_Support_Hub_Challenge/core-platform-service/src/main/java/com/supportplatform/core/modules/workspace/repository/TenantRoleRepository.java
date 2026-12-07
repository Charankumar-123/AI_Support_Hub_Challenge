package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TenantRoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TenantRoleRepository extends JpaRepository<TenantRoleEntity, UUID> {
    List<TenantRoleEntity> findAllByOrderByRoleCodeAsc();
    boolean existsByRoleCode(String roleCode);
}
