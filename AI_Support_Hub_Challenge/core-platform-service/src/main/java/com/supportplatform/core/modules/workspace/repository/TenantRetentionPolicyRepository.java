package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TenantRetentionPolicyEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TenantRetentionPolicyRepository extends JpaRepository<TenantRetentionPolicyEntity, UUID> {
}
