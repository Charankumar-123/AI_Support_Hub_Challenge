package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreditWalletRepository extends JpaRepository<CreditWalletEntity, UUID> {
    Optional<CreditWalletEntity> findByOrganizationId(UUID organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM CreditWalletEntity w WHERE w.organizationId = :orgId")
    Optional<CreditWalletEntity> findByOrganizationIdForUpdate(@Param("orgId") UUID orgId);

    List<CreditWalletEntity> findByOrganizationIdIn(Collection<UUID> organizationIds);
}
