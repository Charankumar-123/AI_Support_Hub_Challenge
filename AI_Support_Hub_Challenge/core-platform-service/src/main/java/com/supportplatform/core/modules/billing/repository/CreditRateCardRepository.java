package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.CreditRateCardEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CreditRateCardRepository extends JpaRepository<CreditRateCardEntity, String> {
    List<CreditRateCardEntity> findByIsActiveTrue();
}
