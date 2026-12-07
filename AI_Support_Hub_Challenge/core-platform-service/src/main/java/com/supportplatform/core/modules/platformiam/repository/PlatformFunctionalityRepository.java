package com.supportplatform.core.modules.platformiam.repository;

import com.supportplatform.core.modules.platformiam.entity.PlatformFunctionalityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlatformFunctionalityRepository extends JpaRepository<PlatformFunctionalityEntity, String> {
    List<PlatformFunctionalityEntity> findAllByOrderBySortOrderAsc();
}
