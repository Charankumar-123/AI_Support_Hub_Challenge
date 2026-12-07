package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.CreditTopUpPackEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CreditTopUpPackRepository extends JpaRepository<CreditTopUpPackEntity, String> {
    List<CreditTopUpPackEntity> findAllByOrderBySortOrderAsc();
    List<CreditTopUpPackEntity> findByIsActiveTrueOrderBySortOrderAsc();
}
