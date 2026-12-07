package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<DepartmentEntity, UUID> {
    List<DepartmentEntity> findAllByOrderByIsDefaultDescNameAsc();
    Optional<DepartmentEntity> findFirstByOrderByIsDefaultDescCreatedAtAsc();
    boolean existsByCode(String code);
}
