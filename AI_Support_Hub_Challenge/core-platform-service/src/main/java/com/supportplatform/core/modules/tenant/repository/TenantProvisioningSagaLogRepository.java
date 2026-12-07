package com.supportplatform.core.modules.tenant.repository;

import com.supportplatform.core.modules.tenant.entity.TenantProvisioningSagaLogEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantProvisioningSagaLogRepository extends JpaRepository<TenantProvisioningSagaLogEntity, UUID> {
    Optional<TenantProvisioningSagaLogEntity> findByRegistrationId(UUID registrationId);
    Optional<TenantProvisioningSagaLogEntity> findByOrganizationId(UUID organizationId);
    long countBySagaStatusNotIgnoreCase(String sagaStatus);

    @Query("""
        SELECT s FROM TenantProvisioningSagaLogEntity s
        WHERE s.sagaStatus = 'FAILED_RETRYABLE'
          AND s.retryCount < 5
          AND (s.nextRetryAt IS NULL OR s.nextRetryAt <= :now)
        ORDER BY s.updatedAt ASC
        """)
    List<TenantProvisioningSagaLogEntity> findRetryableSagas(@Param("now") Instant now, Pageable pageable);
}
