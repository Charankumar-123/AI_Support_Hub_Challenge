package com.supportplatform.core.modules.platformiam.repository;

import com.supportplatform.core.modules.platformiam.entity.PlatformUserEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PlatformUserRepository extends JpaRepository<PlatformUserEntity, UUID> {
    Optional<PlatformUserEntity> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByRoleCode(String roleCode);
    Page<PlatformUserEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
