package com.supportplatform.core.modules.tenant.repository;

import com.supportplatform.core.modules.tenant.entity.TenantPhoneNumberEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantPhoneNumberRepository extends JpaRepository<TenantPhoneNumberEntity, String> {
    Optional<TenantPhoneNumberEntity> findByPhoneNumberE164AndIsActiveTrue(String phoneNumberE164);
    List<TenantPhoneNumberEntity> findByOrganizationIdAndChannelType(UUID organizationId, String channelType);
}
