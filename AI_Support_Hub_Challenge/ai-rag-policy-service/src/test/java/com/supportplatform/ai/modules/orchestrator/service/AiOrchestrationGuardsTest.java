package com.supportplatform.ai.modules.orchestrator.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.modules.orchestrator.tools.StructuredToolPlanner;
import com.supportplatform.ai.modules.platformllm.service.PlatformLlmSettingsService;
import com.supportplatform.ai.modules.studio.entity.AiAgentEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeChunkEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;
import com.supportplatform.ai.modules.studio.repository.AiAgentRepository;
import com.supportplatform.ai.modules.studio.repository.AiConfigVersionRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeChunkRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentRepository;
import com.supportplatform.ai.modules.studio.repository.OrganizationToolRepository;
import com.supportplatform.ai.modules.studio.repository.ToolExecutionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiOrchestrationGuardsTest {

    @Test
    void doesNotFalselyExecuteReadToolOnGeneralCapabilityQuestion() {
        AiOrchestrationService svc = new AiOrchestrationService(
                mock(AiAgentRepository.class),
                mock(AiConfigVersionRepository.class),
                mock(OrganizationToolRepository.class),
                mock(ToolExecutionRepository.class),
                mock(TenantRagRetrievalService.class),
                mock(PlatformLlmSettingsService.class),
                new PromptAssemblyService(),
                new ConversationalQueryRewriter(false, 500),
                new FrustrationAndEscalationGuard(),
                new StructuredToolPlanner(new ObjectMapper()),
                new LanguageDetectorService()
        );

        List<OrganizationToolEntity> tools = List.of(
                OrganizationToolEntity.builder().toolName("get_booking").riskLevel("LOW").isEnabled(true).build()
        );

        // Capability inquiry must NOT execute get_booking
        assertThat(svc.matchTool("can i book a room?", tools)).isEmpty();
        // Explicit existing record lookup DOES match get_booking
        assertThat(svc.matchTool("check my booking #bk102", tools)).isPresent();
    }

    @Test
    void fallbackHandlesClosingsCorrectionsLanguagesAndStripsInternalTags() {
        AiOrchestrationService svc = new AiOrchestrationService(
                mock(AiAgentRepository.class),
                mock(AiConfigVersionRepository.class),
                mock(OrganizationToolRepository.class),
                mock(ToolExecutionRepository.class),
                mock(TenantRagRetrievalService.class),
                mock(PlatformLlmSettingsService.class),
                new PromptAssemblyService(),
                new ConversationalQueryRewriter(false, 500),
                new FrustrationAndEscalationGuard(),
                new StructuredToolPlanner(new ObjectMapper()),
                new LanguageDetectorService()
        );
        AiAgentEntity agent = AiAgentEntity.builder().defaultLanguage("English").build();

        assertThat(svc.buildDeterministicFallbackReply(agent, "no. thanks.", List.of(), null, false, "GENERAL_FAQ"))
                .containsIgnoringCase("welcome");
        assertThat(svc.buildDeterministicFallbackReply(agent, "it's not the answer which i have asked.", List.of(), null, false, "GENERAL_FAQ"))
                .containsIgnoringCase("apologize");
        assertThat(svc.buildDeterministicFallbackReply(agent, "so you can speak only english?", List.of(), null, false, "GENERAL_FAQ"))
                .containsIgnoringCase("English");

        String cleaned = svc.buildDeterministicFallbackReply(
                agent, "check in time",
                List.of("[POLICY_DOC · Check-In Policy] Check-in starts at 2:00 PM."),
                null, false, "GENERAL_FAQ");
        assertThat(cleaned).isEqualTo("Check-in starts at 2:00 PM.");
        assertThat(cleaned).doesNotContain("[POLICY_DOC");
    }

    @Test
    void doesNotFalselyTriggerRefundStatusOrDumpCancellationPolicyOnRoomBookingStatusQueries() {
        StructuredToolPlanner planner = new StructuredToolPlanner(new ObjectMapper());
        List<OrganizationToolEntity> tools = List.of(
                OrganizationToolEntity.builder().toolName("check_refund_status").riskLevel("LOW").isEnabled(true).build(),
                OrganizationToolEntity.builder().toolName("get_booking").riskLevel("LOW").isEnabled(true).build()
        );

        // Turn 1 from real voice transcript: must NOT match check_refund_status on generic word "status"
        var turn1Plan = planner.plan("Yeah. Can I know the book status, room room status?", List.of(), tools);
        assertThat(turn1Plan.decision()).isEqualTo(com.supportplatform.ai.modules.orchestrator.tools.ToolPlanOutcome.Decision.NONE);

        // Turn 2 from real voice transcript: must NOT match any tool without possessive/ID
        var turn2Plan = planner.plan("Can I know the status of the room? Booking?", List.of(), tools);
        assertThat(turn2Plan.decision()).isEqualTo(com.supportplatform.ai.modules.orchestrator.tools.ToolPlanOutcome.Decision.NONE);

        // Possessive booking status query without reference ID must ask for booking reference ID
        var askRefPlan = planner.plan("Can I check my booking status?", List.of(), tools);
        assertThat(askRefPlan.decision()).isEqualTo(com.supportplatform.ai.modules.orchestrator.tools.ToolPlanOutcome.Decision.ASK_MISSING_SLOT);
        assertThat(askRefPlan.tool().getToolName()).isEqualTo("get_booking");
        assertThat(askRefPlan.missingSlotName()).isEqualTo("reference_id");

        // Fallback reply must ask for booking reference instead of dumping unrelated cancellation/refund policy
        AiOrchestrationService svc = new AiOrchestrationService(
                mock(AiAgentRepository.class),
                mock(AiConfigVersionRepository.class),
                mock(OrganizationToolRepository.class),
                mock(ToolExecutionRepository.class),
                mock(TenantRagRetrievalService.class),
                mock(PlatformLlmSettingsService.class),
                new PromptAssemblyService(),
                new ConversationalQueryRewriter(false, 500),
                new FrustrationAndEscalationGuard(),
                planner,
                new LanguageDetectorService()
        );
        AiAgentEntity agent = AiAgentEntity.builder().defaultLanguage("English").build();
        String fallbackTurn2 = svc.buildDeterministicFallbackReply(
                agent,
                "can i know the status of the room? booking?",
                List.of("[POLICY_DOC · Cancellation] Eligible orders or bookings can be cancelled or modified free of charge within 24 hours."),
                null, false, "GENERAL_INQUIRY", askRefPlan);
        assertThat(fallbackTurn2).containsIgnoringCase("booking").doesNotContain("24 hours");
    }

    @Test
    void ragReturnsEmptyInsteadOfUnrelatedChunksWhenNothingMatches() {
        KnowledgeChunkRepository chunkRepo = mock(KnowledgeChunkRepository.class);
        KnowledgeDocumentRepository docRepo = mock(KnowledgeDocumentRepository.class);
        UUID docId = UUID.randomUUID();

        when(docRepo.findByStatusIgnoreCaseAndVisibilityScopeIgnoreCaseOrderByCreatedAtDesc(
                eq("PUBLISHED"), eq("PUBLIC_CUSTOMER"), any(Pageable.class)))
                .thenReturn(List.of(KnowledgeDocumentEntity.builder()
                        .id(docId).title("Cancellation Policy").sourceType("POLICY_DOC")
                        .visibilityScope("PUBLIC_CUSTOMER").status("PUBLISHED").build()));
        when(chunkRepo.findByDocumentIdInAndVisibilityScopeOrderByCreatedAtDesc(
                anyCollection(), eq("PUBLIC_CUSTOMER"), any(Pageable.class)))
                .thenReturn(List.of(KnowledgeChunkEntity.builder()
                        .id(UUID.randomUUID()).documentId(docId).visibilityScope("PUBLIC_CUSTOMER")
                        .content("Flexible bookings can be cancelled free of charge 24 hours before check-in.").build()));

        TenantRagRetrievalService rag = new TenantRagRetrievalService(chunkRepo, docRepo);
        assertThat(rag.retrieveRelevantPublicChunks("No. Thanks.", 4)).isEmpty();
        assertThat(rag.retrieveRelevantPublicChunks("So you can speak only English?", 4)).isEmpty();
    }
}
