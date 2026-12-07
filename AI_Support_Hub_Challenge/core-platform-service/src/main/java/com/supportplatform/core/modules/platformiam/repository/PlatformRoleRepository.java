package com.supportplatform.core.modules.platformiam.repository;

import com.supportplatform.core.modules.platformiam.entity.PlatformRoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformRoleRepository extends JpaRepository<PlatformRoleEntity, String> {
}
