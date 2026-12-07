package com.supportplatform.ai.modules.orchestrator;

import com.supportplatform.ai.modules.orchestrator.service.TenantRagRetrievalService;
import com.supportplatform.ai.modules.studio.entity.KnowledgeChunkEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import com.supportplatform.ai.modules.studio.repository.KnowledgeChunkRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantRagRetrievalServiceTest {

    @Test
    void retrievesBoundedPublishedPublicChunksAndPrioritizesPolicyDocs() {
        KnowledgeChunkRepository chunkRepo = mock(KnowledgeChunkRepository.class);
        KnowledgeDocumentRepository docRepo = mock(KnowledgeDocumentRepository.class);

        UUID policyDocId = UUID.randomUUID();
        UUID markdownDocId = UUID.randomUUID();

        KnowledgeDocumentEntity policyDoc = KnowledgeDocumentEntity.builder()
                .id(policyDocId).title("Cancellation & Refund Policy").sourceType("POLICY_DOC")
                .visibilityScope("PUBLIC_CUSTOMER").status("PUBLISHED").build();
        KnowledgeDocumentEntity markdownDoc = KnowledgeDocumentEntity.builder()
                .id(markdownDocId).title("General Notes").sourceType("MARKDOWN")
                .visibilityScope("PUBLIC_CUSTOMER").status("PUBLISHED").build();

        when(docRepo.findByStatusIgnoreCaseAndVisibilityScopeIgnoreCaseOrderByCreatedAtDesc(
                eq("PUBLISHED"), eq("PUBLIC_CUSTOMER"), any(Pageable.class)))
                .thenReturn(List.of(policyDoc, markdownDoc));

        when(chunkRepo.findByDocumentIdInAndVisibilityScopeOrderByCreatedAtDesc(
                anyCollection(), eq("PUBLIC_CUSTOMER"), any(Pageable.class)))
                .thenReturn(List.of(
                        KnowledgeChunkEntity.builder().id(UUID.randomUUID()).documentId(markdownDocId)
                                .visibilityScope("PUBLIC_CUSTOMER").content("Refund requests take 5 business days.").build(),
                        KnowledgeChunkEntity.builder().id(UUID.randomUUID()).documentId(policyDocId)
                                .visibilityScope("PUBLIC_CUSTOMER").content("Free cancellation up to 24 hours before check-in for full refund.").build()
                ));

        TenantRagRetrievalService service = new TenantRagRetrievalService(chunkRepo, docRepo);
        List<String> results = service.retrieveRelevantPublicChunks("What is your refund cancellation policy?", 2);

        assertThat(results).hasSize(2);
        // POLICY_DOC with title + content match should rank #1
        assertThat(results.get(0)).startsWith("[POLICY_DOC · Cancellation & Refund Policy]");
        // Unbounded findAll must NEVER be called
        verify(docRepo, never()).findAllByOrderByCreatedAtDesc();
        verify(chunkRepo, never()).findByVisibilityScopeOrderByCreatedAtDesc(any());
    }
}
