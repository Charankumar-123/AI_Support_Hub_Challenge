package com.supportplatform.core.modules.tenant.repository;

import com.supportplatform.core.modules.tenant.entity.OnboardingRegistrationEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OnboardingRegistrationRepository extends JpaRepository<OnboardingRegistrationEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM OnboardingRegistrationEntity r WHERE r.id = :id")
    Optional<OnboardingRegistrationEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
        SELECT r FROM OnboardingRegistrationEntity r
        WHERE r.tenantKey = :tenantKey
          AND (r.status IN ('PAYMENT_CAPTURED', 'PROVISIONING', 'ACTIVE', 'PROVISION_FAILED_RETRYABLE')
               OR (r.status = 'PENDING_PAYMENT' AND r.expiresAt > :now))
        """)
    List<OnboardingRegistrationEntity> findActiveReservationsByTenantKey(
            @Param("tenantKey") String tenantKey,
            @Param("now") Instant now);
}
