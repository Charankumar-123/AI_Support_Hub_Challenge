package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.SubscriptionPlanEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlanEntity, String> {
    List<SubscriptionPlanEntity> findAllByOrderBySortOrderAsc();
    List<SubscriptionPlanEntity> findByIsActiveTrueOrderBySortOrderAsc();
}
