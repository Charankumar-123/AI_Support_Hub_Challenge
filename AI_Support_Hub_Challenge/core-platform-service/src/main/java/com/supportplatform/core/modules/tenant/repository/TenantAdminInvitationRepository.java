package com.supportplatform.core.modules.tenant.repository;

import com.supportplatform.core.modules.tenant.entity.TenantAdminInvitationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantAdminInvitationRepository extends JpaRepository<TenantAdminInvitationEntity, UUID> {
    Optional<TenantAdminInvitationEntity> findByTokenHash(String tokenHash);
    Optional<TenantAdminInvitationEntity> findFirstByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);
    Optional<TenantAdminInvitationEntity> findFirstByOrganizationIdAndEmailIgnoreCaseOrderByCreatedAtDesc(UUID organizationId, String email);
    List<TenantAdminInvitationEntity> findByOrganizationIdAndStatusIgnoreCase(UUID organizationId, String status);
    List<TenantAdminInvitationEntity> findByOrganizationIdAndEmailIgnoreCaseAndStatusIgnoreCase(UUID organizationId, String email, String status);
    List<TenantAdminInvitationEntity> findByOrganizationIdInOrderByCreatedAtDesc(Collection<UUID> organizationIds);
}
