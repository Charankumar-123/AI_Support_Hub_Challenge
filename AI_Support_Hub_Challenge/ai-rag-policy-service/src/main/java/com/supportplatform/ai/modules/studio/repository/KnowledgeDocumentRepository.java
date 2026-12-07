package com.supportplatform.ai.modules.studio.repository;

import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocumentEntity, UUID> {
    List<KnowledgeDocumentEntity> findAllByOrderByCreatedAtDesc();
    List<KnowledgeDocumentEntity> findByStatusIgnoreCaseAndVisibilityScopeIgnoreCaseOrderByCreatedAtDesc(
            String status, String visibilityScope, Pageable pageable);
}
