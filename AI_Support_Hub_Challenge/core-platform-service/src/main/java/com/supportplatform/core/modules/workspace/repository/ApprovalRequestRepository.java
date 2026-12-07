package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.ApprovalRequestEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequestEntity, UUID> {
    Page<ApprovalRequestEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<ApprovalRequestEntity> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);
}
