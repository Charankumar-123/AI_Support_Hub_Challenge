package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<CustomerEntity, UUID> {
    @Query("""
            SELECT c FROM CustomerEntity c
            WHERE LOWER(COALESCE(c.primaryPhone, '')) = LOWER(:handle)
               OR LOWER(COALESCE(c.primaryEmail, '')) = LOWER(:handle)
               OR LOWER(c.internalCode) = LOWER(:handle)
            ORDER BY c.createdAt ASC
            """)
    Optional<CustomerEntity> findFirstByHandle(@Param("handle") String handle);
}
