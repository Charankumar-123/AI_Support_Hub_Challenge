package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantUserRepository extends JpaRepository<TenantUserEntity, UUID> {
    Optional<TenantUserEntity> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    long countByStatus(String status);
    long countByStatusIn(Collection<String> statuses);
    List<TenantUserEntity> findByStatusAndRoleCodeInOrderByFullNameAsc(String status, Collection<String> roleCodes);
}
