package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.CustomerIdentityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CustomerIdentityRepository extends JpaRepository<CustomerIdentityEntity, UUID> {
    Optional<CustomerIdentityEntity> findByChannelTypeAndExternalHandle(String channelType, String externalHandle);
}
