package com.supportplatform.core.modules.platformiam.repository;

import com.supportplatform.core.modules.platformiam.entity.PlatformUserFunctionalityOverrideEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PlatformUserFunctionalityOverrideRepository
        extends JpaRepository<PlatformUserFunctionalityOverrideEntity, UUID> {
    List<PlatformUserFunctionalityOverrideEntity> findByPlatformUserId(UUID platformUserId);
    void deleteByPlatformUserId(UUID platformUserId);
}
