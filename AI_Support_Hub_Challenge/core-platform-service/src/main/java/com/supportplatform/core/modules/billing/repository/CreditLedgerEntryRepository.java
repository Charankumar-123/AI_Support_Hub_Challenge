package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.CreditLedgerEntryEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CreditLedgerEntryRepository extends JpaRepository<CreditLedgerEntryEntity, UUID> {
    boolean existsByIdempotencyKey(String idempotencyKey);
    Page<CreditLedgerEntryEntity> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);
}
