package com.supportplatform.ai.modules.studio;

import com.supportplatform.ai.global.security.TenantJwtPrincipal;
import com.supportplatform.ai.modules.orchestrator.rag.HybridRrfRagRetrievalService;
import com.supportplatform.ai.modules.orchestrator.service.AiOrchestrationService;
import com.supportplatform.ai.modules.studio.chunking.DocumentChunkerFactory;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import com.supportplatform.ai.modules.studio.repository.AiAgentRepository;
import com.supportplatform.ai.modules.studio.repository.AiConfigVersionRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeChunkRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentRepository;
import com.supportplatform.ai.modules.studio.repository.OrganizationToolRepository;
import com.supportplatform.ai.modules.studio.repository.ToolExecutionRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiStudioCacheEvictionTest {

    @Test
    void evictsTenantAiCacheImmediatelyWhenKnowledgeDocumentStatusChanges() {
        AiAgentRepository agentRepo = mock(AiAgentRepository.class);
        AiConfigVersionRepository versionRepo = mock(AiConfigVersionRepository.class);
        KnowledgeDocumentRepository docRepo = mock(KnowledgeDocumentRepository.class);
        KnowledgeChunkRepository chunkRepo = mock(KnowledgeChunkRepository.class);
        OrganizationToolRepository toolRepo = mock(OrganizationToolRepository.class);
        ToolExecutionRepository execRepo = mock(ToolExecutionRepository.class);
        AiOrchestrationService orchestrator = mock(AiOrchestrationService.class);

        UUID docId = UUID.randomUUID();
        KnowledgeDocumentEntity doc = KnowledgeDocumentEntity.builder()
                .id(docId)
                .title("Refund Policy")
                .sourceType("POLICY_DOC")
                .visibilityScope("PUBLIC_CUSTOMER")
                .status("PUBLISHED")
                .activeVersion(1)
                .build();
        when(docRepo.findById(docId)).thenReturn(Optional.of(doc));
        when(docRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(chunkRepo.countByDocumentId(docId)).thenReturn(2L);

        TenantJwtPrincipal principal = mock(TenantJwtPrincipal.class);
        when(principal.getTenantSchema()).thenReturn("tenant_eoxys");

        AiStudioService studioService = new AiStudioService(
                agentRepo, versionRepo, docRepo, chunkRepo, toolRepo, execRepo, orchestrator,
                mock(DocumentChunkerFactory.class), mock(HybridRrfRagRetrievalService.class));

        studioService.updateDocumentStatus(principal, docId, "ARCHIVED");

        verify(orchestrator, times(1)).evictTenantCache("tenant_eoxys");
    }
}
