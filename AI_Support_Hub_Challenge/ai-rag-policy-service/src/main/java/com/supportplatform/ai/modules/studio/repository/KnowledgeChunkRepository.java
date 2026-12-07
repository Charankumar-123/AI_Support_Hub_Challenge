package com.supportplatform.ai.modules.studio.repository;

import com.supportplatform.ai.modules.studio.entity.KnowledgeChunkEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunkEntity, UUID> {
    List<KnowledgeChunkEntity> findByDocumentIdOrderByChunkIndexAsc(UUID documentId);
    List<KnowledgeChunkEntity> findByVisibilityScopeOrderByCreatedAtDesc(String visibilityScope);
    List<KnowledgeChunkEntity> findByDocumentIdInAndVisibilityScopeOrderByCreatedAtDesc(
            Collection<UUID> documentIds, String visibilityScope, Pageable pageable);
    long countByDocumentId(UUID documentId);
}
