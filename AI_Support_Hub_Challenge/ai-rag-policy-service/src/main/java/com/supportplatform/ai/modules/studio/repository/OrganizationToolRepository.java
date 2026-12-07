package com.supportplatform.ai.modules.studio.repository;

import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrganizationToolRepository extends JpaRepository<OrganizationToolEntity, UUID> {
    List<OrganizationToolEntity> findAllByOrderByCategoryAscToolNameAsc();
}
