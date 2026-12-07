package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TenantAuditLogRepository extends JpaRepository<TenantAuditLogEntity, UUID> {
    Page<TenantAuditLogEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
