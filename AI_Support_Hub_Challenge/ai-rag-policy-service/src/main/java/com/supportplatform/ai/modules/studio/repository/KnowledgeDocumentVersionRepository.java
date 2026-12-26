package com.supportplatform.ai.modules.studio.repository;

import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentVersionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KnowledgeDocumentVersionRepository extends JpaRepository<KnowledgeDocumentVersionEntity, UUID> {
    List<KnowledgeDocumentVersionEntity> findByDocumentIdOrderByVersionNumberDesc(UUID documentId);
    Optional<KnowledgeDocumentVersionEntity> findByDocumentIdAndVersionNumber(UUID documentId, Integer versionNumber);
    Optional<KnowledgeDocumentVersionEntity> findTopByDocumentIdOrderByVersionNumberDesc(UUID documentId);
}
