package com.supportplatform.core.modules.platformiam.repository;

import com.supportplatform.core.modules.platformiam.entity.PlatformRoleFunctionalityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlatformRoleFunctionalityRepository
        extends JpaRepository<PlatformRoleFunctionalityEntity, PlatformRoleFunctionalityEntity.PlatformRoleFuncId> {
    List<PlatformRoleFunctionalityEntity> findByRoleCodeOrderByFunctionalityCodeAsc(String roleCode);
}
