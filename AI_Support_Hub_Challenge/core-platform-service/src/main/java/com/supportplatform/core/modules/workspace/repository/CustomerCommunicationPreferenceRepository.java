package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.CustomerCommunicationPreferenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CustomerCommunicationPreferenceRepository
        extends JpaRepository<CustomerCommunicationPreferenceEntity, UUID> {
    Optional<CustomerCommunicationPreferenceEntity> findByCustomerId(UUID customerId);
}
