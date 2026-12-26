package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.TenantMonthlyUsageEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TenantMonthlyUsageRepository extends JpaRepository<TenantMonthlyUsageEntity, UUID> {
    Optional<TenantMonthlyUsageEntity> findByOrganizationIdAndUsageMonth(UUID organizationId, String usageMonth);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM TenantMonthlyUsageEntity u WHERE u.organizationId = :orgId AND u.usageMonth = :month")
    Optional<TenantMonthlyUsageEntity> findForUpdate(@Param("orgId") UUID orgId, @Param("month") String month);
}
