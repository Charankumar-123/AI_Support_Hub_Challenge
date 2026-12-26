package com.supportplatform.ai.modules.studio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.global.security.TenantJwtPrincipal;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnRequestDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.RagSourceDto;
import com.supportplatform.ai.modules.orchestrator.rag.HybridRrfRagRetrievalService;
import com.supportplatform.ai.modules.orchestrator.service.AiOrchestrationService;
import com.supportplatform.ai.modules.orchestrator.service.ConversationalQueryRewriter;
import com.supportplatform.ai.modules.orchestrator.service.FrustrationAndEscalationGuard;
import com.supportplatform.ai.modules.orchestrator.service.LanguageDetectorService;
import com.supportplatform.ai.modules.orchestrator.service.PromptAssemblyService;
import com.supportplatform.ai.modules.orchestrator.service.TenantRagRetrievalService;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.tools.StructuredToolPlanner;
import com.supportplatform.ai.modules.platformllm.service.PlatformLlmSettingsService;
import com.supportplatform.ai.modules.studio.AiStudioDtos.CreateKnowledgeDocRequestDto;
import com.supportplatform.ai.modules.studio.chunking.DocumentChunkerFactory;
import com.supportplatform.ai.modules.studio.chunking.FaqPairChunkingStrategy;
import com.supportplatform.ai.modules.studio.chunking.SectionAwareChunkingStrategy;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentVersionEntity;
import com.supportplatform.ai.modules.studio.repository.AiAgentRepository;
import com.supportplatform.ai.modules.studio.repository.AiConfigVersionRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeChunkRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentVersionRepository;
import com.supportplatform.ai.modules.studio.repository.OrganizationToolRepository;
import com.supportplatform.ai.modules.studio.repository.ToolExecutionRepository;
import com.supportplatform.ai.modules.studio.service.DocumentTextExtractorService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class Phase6KnowledgeAndRagTest {

    @Test
    void extractsTextFromRealPdfDocxAndTxtAndRejectsUnsupported() throws Exception {
        DocumentTextExtractorService extractor = new DocumentTextExtractorService();

        // 1. Real PDF via PDFBox
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        try (PDDocument pdf = new PDDocument()) {
            PDPage page = new PDPage();
            pdf.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(pdf, page)) {
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Return Refund Policy: Electronics can be returned within 7 days of delivery.");
                cs.endText();
            }
            pdf.save(pdfOut);
        }
        var pdfRes = extractor.extract(new MockMultipartFile(
                "file", "Return_Refund_Policy.pdf", "application/pdf", pdfOut.toByteArray()));
        assertThat(pdfRes.inferredTitle()).isEqualTo("Return Refund Policy");
        assertThat(pdfRes.extractedText()).contains("returned within 7 days");

        // 2. Real DOCX via Apache POI
        ByteArrayOutputStream docxOut = new ByteArrayOutputStream();
        try (XWPFDocument docx = new XWPFDocument()) {
            docx.createParagraph().createRun().setText("Product Manual: Hold power button for 3 seconds to pair.");
            docx.write(docxOut);
        }
        var docxRes = extractor.extract(new MockMultipartFile(
                "file", "Headphones_Manual.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", docxOut.toByteArray()));
        assertThat(docxRes.extractedText()).contains("power button for 3 seconds");

        // 3. TXT extraction & unsupported extension rejection
        var txtRes = extractor.extract(new MockMultipartFile(
                "file", "shipping_faq.txt", "text/plain", "Standard shipping takes 2 days.".getBytes(StandardCharsets.UTF_8)));
        assertThat(txtRes.extractedText()).isEqualTo("Standard shipping takes 2 days.");

        assertThatThrownBy(() -> extractor.extract(new MockMultipartFile(
                "file", "malware.exe", "application/octet-stream", new byte[]{1, 2, 3})))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void publishesKnowledgeDocumentVersionsAndSupportsRollback() {
        KnowledgeDocumentRepository docRepo = mock(KnowledgeDocumentRepository.class);
        KnowledgeChunkRepository chunkRepo = mock(KnowledgeChunkRepository.class);
        KnowledgeDocumentVersionRepository verRepo = mock(KnowledgeDocumentVersionRepository.class);
        HybridRrfRagRetrievalService ragSvc = mock(HybridRrfRagRetrievalService.class);

        DocumentChunkerFactory chunker = new DocumentChunkerFactory(
                List.of(new FaqPairChunkingStrategy(), new SectionAwareChunkingStrategy()));
        AiStudioService studio = new AiStudioService(
                mock(AiAgentRepository.class),
                mock(AiConfigVersionRepository.class),
                docRepo,
                chunkRepo,
                mock(OrganizationToolRepository.class),
                mock(ToolExecutionRepository.class),
                mock(AiOrchestrationService.class),
                chunker,
                ragSvc);
        ReflectionTestUtils.setField(studio, "documentVersionRepository", verRepo);
        ReflectionTestUtils.setField(studio, "documentTextExtractorService", new DocumentTextExtractorService());

        when(docRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(chunkRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(verRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(chunkRepo.countByDocumentId(any())).thenReturn(1L);

        TenantJwtPrincipal principal = TenantJwtPrincipal.builder()
                .tenantSchema("tenant_ecommerce_tenant")
                .fullName("ModernStore Admin")
                .email("admin@modernstore.com")
                .build();

        // v1 via PDF upload
        MockMultipartFile txtV1 = new MockMultipartFile(
                "file", "Return_Policy.txt", "text/plain",
                "Customers can return products within 7 days of delivery.".getBytes(StandardCharsets.UTF_8));
        var v1Dto = studio.uploadDocumentFile(principal, txtV1, "Return Policy", "POLICY_DOC", "PUBLIC_CUSTOMER", null);
        assertThat(v1Dto.getActiveVersion()).isEqualTo(1);
        assertThat(v1Dto.getOriginalFilename()).isEqualTo("Return_Policy.txt");

        UUID docId = v1Dto.getId();
        KnowledgeDocumentEntity storedDoc = KnowledgeDocumentEntity.builder()
                .id(docId).title("Return Policy").sourceType("POLICY_DOC")
                .visibilityScope("PUBLIC_CUSTOMER").status("PUBLISHED").activeVersion(1).build();
        KnowledgeDocumentVersionEntity v1Snapshot = KnowledgeDocumentVersionEntity.builder()
                .id(UUID.randomUUID()).documentId(docId).versionNumber(1)
                .title("Return Policy").sourceType("POLICY_DOC")
                .contentText("Customers can return products within 7 days of delivery.").chunkCount(1).build();

        when(docRepo.findById(docId)).thenReturn(Optional.of(storedDoc));
        when(verRepo.findTopByDocumentIdOrderByVersionNumberDesc(docId)).thenReturn(Optional.of(v1Snapshot));
        when(verRepo.findByDocumentIdAndVersionNumber(docId, 1)).thenReturn(Optional.of(v1Snapshot));

        // Publish v2
        var v2Dto = studio.publishDocumentNewVersion(
                principal, docId,
                CreateKnowledgeDocRequestDto.builder()
                        .title("Return Policy")
                        .sourceType("POLICY_DOC")
                        .visibilityScope("PUBLIC_CUSTOMER")
                        .content("Updated: Returns accepted up to 14 days.")
                        .build(),
                null);
        assertThat(v2Dto.getActiveVersion()).isEqualTo(2);

        // Rollback to v1
        var rolled = studio.rollbackDocumentVersion(principal, docId, 1);
        assertThat(rolled.getActiveVersion()).isEqualTo(1);
    }

    @Test
    void returnsSourcesWhenMatchedAndTriggersLowConfidenceClarificationWhenMissing() {
        TenantRagRetrievalService ragSvc = mock(TenantRagRetrievalService.class);
        PlatformLlmSettingsService llmSettings = mock(PlatformLlmSettingsService.class);
        LlmProviderStrategy offlineStrategy = mock(LlmProviderStrategy.class);
        when(offlineStrategy.providerKey()).thenReturn("OLLAMA");
        when(llmSettings.resolveActiveStrategy()).thenReturn(offlineStrategy);
        when(llmSettings.getActiveSelection()).thenReturn(
                new PlatformLlmSettingsService.ActiveLlmSelection(
                        "OLLAMA", "llama3.1", "TEST", java.time.Instant.now()));
        when(offlineStrategy.generate(anyString(), any())).thenReturn(
                com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult.builder()
                        .providerUsed("OLLAMA").modelUsed("llama3.1").content("").fallbackUsed(true).build());

        AiOrchestrationService orchestrator = new AiOrchestrationService(
                mock(AiAgentRepository.class),
                mock(AiConfigVersionRepository.class),
                mock(OrganizationToolRepository.class),
                mock(ToolExecutionRepository.class),
                ragSvc,
                llmSettings,
                new PromptAssemblyService(),
                new ConversationalQueryRewriter(false, 500),
                new FrustrationAndEscalationGuard(),
                new StructuredToolPlanner(new ObjectMapper()),
                new LanguageDetectorService());

        UUID policyDocId = UUID.randomUUID();
        when(ragSvc.retrieveRichPublicHits(anyString(), anyInt())).thenReturn(List.of(
                RagSourceDto.builder()
                        .documentId(policyDocId)
                        .title("Return_Refund_Policy.pdf")
                        .sourceType("POLICY_DOC")
                        .versionNumber(1)
                        .snippet("Returns are accepted within 7 days of delivery with original packaging.")
                        .score(0.88)
                        .build()
        ));

        var hitTurn = orchestrator.orchestrateTurn(OrchestrateTurnRequestDto.builder()
                .customerMessage("Can I return a product after seven days?")
                .channel("WEB_TEXT_CHAT")
                .build());
        assertThat(hitTurn.getSourcesUsed()).hasSize(1);
        assertThat(hitTurn.getSourcesUsed().get(0).getTitle()).isEqualTo("Return_Refund_Policy.pdf");
        assertThat(hitTurn.getLowConfidence()).isFalse();
        assertThat(hitTurn.getReplyText()).contains("7 days");

        // Unindexed unknown question -> low confidence & asks clarification instead of inventing
        when(ragSvc.retrieveRichPublicHits(anyString(), anyInt())).thenReturn(List.of());
        when(ragSvc.retrieveRelevantPublicChunks(anyString(), anyInt())).thenReturn(List.of());
        var missTurn = orchestrator.orchestrateTurn(OrchestrateTurnRequestDto.builder()
                .customerMessage("Do you accept gold bars for international customs clearance?")
                .channel("WEB_TEXT_CHAT")
                .build());
        assertThat(missTurn.getSourcesUsed()).isEmpty();
        assertThat(missTurn.getLowConfidence()).isTrue();
        assertThat(missTurn.getClarificationNeeded()).isTrue();
        assertThat(missTurn.getReplyText()).containsIgnoringCase("clarify");
    }
}
