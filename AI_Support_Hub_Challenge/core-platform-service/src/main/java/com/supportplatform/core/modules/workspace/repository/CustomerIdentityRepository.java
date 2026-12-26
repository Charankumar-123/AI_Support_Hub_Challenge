package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.CustomerIdentityEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerIdentityRepository extends JpaRepository<CustomerIdentityEntity, UUID> {
    Optional<CustomerIdentityEntity> findByChannelTypeAndExternalHandle(String channelType, String externalHandle);
    List<CustomerIdentityEntity> findByCustomerIdOrderByCreatedAtAsc(UUID customerId);

    @Query("""
            SELECT ci FROM CustomerIdentityEntity ci
            WHERE LOWER(ci.externalHandle) = LOWER(:handle)
            ORDER BY ci.createdAt ASC
            """)
    List<CustomerIdentityEntity> findAllByExternalHandleIgnoreCase(@Param("handle") String handle);
}
