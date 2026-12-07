package com.supportplatform.core.modules.billing.repository;

import com.supportplatform.core.modules.billing.entity.PaymentTransactionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransactionEntity, UUID> {
    Optional<PaymentTransactionEntity> findByRazorpayOrderId(String razorpayOrderId);
    Optional<PaymentTransactionEntity> findByIdempotencyKey(String idempotencyKey);
    Optional<PaymentTransactionEntity> findFirstByRegistrationIdOrderByCreatedAtDesc(UUID registrationId);
}
