package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.UserDepartmentAssignmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface UserDepartmentAssignmentRepository extends JpaRepository<UserDepartmentAssignmentEntity, UUID> {
    List<UserDepartmentAssignmentEntity> findByUserId(UUID userId);
    void deleteByUserId(UUID userId);
}
