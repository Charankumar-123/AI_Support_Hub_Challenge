package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketCategoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketCategoryRepository extends JpaRepository<TicketCategoryEntity, UUID> {
    List<TicketCategoryEntity> findByIsActiveTrueOrderBySortOrderAscNameAsc();
    Optional<TicketCategoryEntity> findByCodeIgnoreCase(String code);
}
