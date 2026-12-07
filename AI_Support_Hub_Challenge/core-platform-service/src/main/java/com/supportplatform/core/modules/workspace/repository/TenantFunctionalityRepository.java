package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TenantFunctionalityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TenantFunctionalityRepository extends JpaRepository<TenantFunctionalityEntity, String> {
    List<TenantFunctionalityEntity> findAllByOrderBySortOrderAsc();
}
