package com.supportplatform.ai.modules.studio;

import com.supportplatform.ai.global.multitenancy.TenantContextHolder;
import com.supportplatform.ai.global.security.TenantJwtPrincipal;
import com.supportplatform.ai.modules.orchestrator.rag.HybridRrfRagRetrievalService;
import com.supportplatform.ai.modules.orchestrator.service.AiOrchestrationService;
import com.supportplatform.ai.modules.studio.chunking.ChunkDraft;
import com.supportplatform.ai.modules.studio.chunking.DocumentChunkerFactory;
import com.supportplatform.ai.modules.studio.AiStudioDtos.AiAgentSummaryDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.AiConfigVersionDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.CreateKnowledgeDocRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.CreateToolRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.KnowledgeChunkDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.KnowledgeDocumentDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.OrganizationToolDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.PublishAiConfigVersionRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.ToolExecutionSummaryDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.UpdateToolPolicyRequestDto;
import com.supportplatform.ai.modules.studio.entity.AiAgentEntity;
import com.supportplatform.ai.modules.studio.entity.AiConfigVersionEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeChunkEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;
import com.supportplatform.ai.modules.studio.repository.AiAgentRepository;
import com.supportplatform.ai.modules.studio.repository.AiConfigVersionRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeChunkRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentRepository;
import com.supportplatform.ai.modules.studio.repository.OrganizationToolRepository;
import com.supportplatform.ai.modules.studio.repository.ToolExecutionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 100% JPA Repository-backed AI Studio & RAG Knowledge Service.
 * Tenant schema isolation is enforced transparently by TenantContextHolder + Hibernate MultiTenantConnectionProvider.
 */
@Service
@RequiredArgsConstructor
public class AiStudioService {

    private static final Set<String> ALLOWED_SOURCE_TYPES = Set.of(
            "POLICY_DOC", "FAQ", "MARKDOWN", "SOP", "URL"
    );

    private final AiAgentRepository agentRepository;
    private final AiConfigVersionRepository configVersionRepository;
    private final KnowledgeDocumentRepository documentRepository;
    private final KnowledgeChunkRepository chunkRepository;
    private final OrganizationToolRepository toolRepository;
    private final ToolExecutionRepository toolExecutionRepository;
    private final AiOrchestrationService aiOrchestrationService;
    private final DocumentChunkerFactory documentChunkerFactory;
    private final HybridRrfRagRetrievalService hybridRrfRagRetrievalService;

    @Transactional(readOnly = true)
    public List<AiAgentSummaryDto> listAiAgents(TenantJwtPrincipal principal) {
        return agentRepository.findAllByOrderByCreatedAtAsc().stream()
                .map(this::toAgentDto)
                .toList();
    }

    @Transactional
    public AiAgentSummaryDto publishNewConfigVersion(
            TenantJwtPrincipal principal, UUID agentId, PublishAiConfigVersionRequestDto req) {
        AiAgentEntity agent = agentRepository.findById(agentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "AI agent not found."));

        int nextVer = configVersionRepository.findTopByAiAgentIdOrderByVersionNumberDesc(agentId)
                .map(v -> v.getVersionNumber() + 1)
                .orElse(1);

        configVersionRepository.save(AiConfigVersionEntity.builder()
                .id(UUID.randomUUID())
                .aiAgentId(agentId)
                .versionNumber(nextVer)
                .modelProvider(req.getModelProvider().trim())
                .modelName(req.getModelName().trim())
                .confidenceThreshold(req.getConfidenceThreshold())
                .maxClarificationTurns(req.getMaxClarificationTurns())
                .systemInstructions(req.getSystemInstructions().trim())
                .build());

        agent.setName(req.getAgentName().trim());
        agent.setPersonaTone(req.getPersonaTone().trim());
        agent.setDefaultLanguage(req.getDefaultLanguage().trim());
        agent.setActiveVersionNumber(nextVer);
        agentRepository.save(agent);
        evictTenantAiCache(principal);

        return toAgentDto(agent);
    }

    @Transactional
    public AiAgentSummaryDto rollbackConfigVersion(TenantJwtPrincipal principal, UUID agentId, int targetVersion) {
        AiAgentEntity agent = agentRepository.findById(agentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "AI agent not found."));
        configVersionRepository.findByAiAgentIdAndVersionNumber(agentId, targetVersion)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Config version v" + targetVersion + " not found."));

        agent.setActiveVersionNumber(targetVersion);
        agentRepository.save(agent);
        evictTenantAiCache(principal);
        return toAgentDto(agent);
    }

    @Transactional(readOnly = true)
    public List<KnowledgeDocumentDto> listDocuments(TenantJwtPrincipal principal) {
        return documentRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toDocDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<KnowledgeChunkDto> listDocumentChunks(TenantJwtPrincipal principal, UUID docId) {
        return chunkRepository.findByDocumentIdOrderByChunkIndexAsc(docId).stream()
                .map(c -> KnowledgeChunkDto.builder()
                        .id(c.getId())
                        .chunkIndex(c.getChunkIndex())
                        .visibilityScope(c.getVisibilityScope())
                        .content(c.getContent())
                        .tokenCount(c.getTokenCount())
                        .build())
                .toList();
    }

    @Transactional
    public KnowledgeDocumentDto createDocument(TenantJwtPrincipal principal, CreateKnowledgeDocRequestDto req) {
        UUID docId = UUID.randomUUID();
        String scope = "INTERNAL_AGENT_ONLY".equalsIgnoreCase(req.getVisibilityScope())
                ? "INTERNAL_AGENT_ONLY" : "PUBLIC_CUSTOMER";
        String rawType = req.getSourceType() != null ? req.getSourceType().trim().toUpperCase() : "POLICY_DOC";
        String sourceType = ALLOWED_SOURCE_TYPES.contains(rawType) ? rawType : "POLICY_DOC";

        KnowledgeDocumentEntity saved = documentRepository.save(KnowledgeDocumentEntity.builder()
                .id(docId)
                .title(req.getTitle().trim())
                .sourceType(sourceType)
                .visibilityScope(scope)
                .status("PUBLISHED")
                .activeVersion(1)
                .build());

        List<ChunkDraft> chunks = documentChunkerFactory.chunkDocument(sourceType, req.getTitle().trim(), req.getContent().trim());
        String tenantSchema = resolveTenantSchema(principal);
        List<KnowledgeChunkEntity> savedChunks = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            ChunkDraft draft = chunks.get(i);
            KnowledgeChunkEntity chunkEntity = chunkRepository.save(KnowledgeChunkEntity.builder()
                    .id(UUID.randomUUID())
                    .documentId(docId)
                    .chunkIndex(i + 1)
                    .visibilityScope(scope)
                    .sectionHeading(draft.sectionHeading())
                    .content(draft.content())
                    .tokenCount(draft.estimatedTokens())
                    .build());
            savedChunks.add(chunkEntity);
        }
        chunkRepository.flush();
        for (KnowledgeChunkEntity chunkEntity : savedChunks) {
            String textToEmbed = (req.getTitle().trim() + " "
                    + (chunkEntity.getSectionHeading() != null ? chunkEntity.getSectionHeading() : "")
                    + "\n" + chunkEntity.getContent()).trim();
            hybridRrfRagRetrievalService.indexChunkEmbedding(tenantSchema, chunkEntity.getId(), textToEmbed);
        }

        evictTenantAiCache(principal);
        return toDocDto(saved);
    }

    @Transactional
    public java.util.Map<String, Object> reindexKnowledgeBase(TenantJwtPrincipal principal) {
        String tenantSchema = resolveTenantSchema(principal);
        List<KnowledgeDocumentEntity> docs = documentRepository.findAllByOrderByCreatedAtDesc();
        int rechunkedDocs = 0;
        int indexedChunks = 0;

        for (KnowledgeDocumentEntity doc : docs) {
            if (!"PUBLISHED".equalsIgnoreCase(doc.getStatus())) {
                continue;
            }
            List<KnowledgeChunkEntity> existing = chunkRepository.findByDocumentIdOrderByChunkIndexAsc(doc.getId());
            if (existing.isEmpty()) {
                continue;
            }
            String fullContent = existing.stream()
                    .map(KnowledgeChunkEntity::getContent)
                    .filter(c -> c != null && !c.isBlank())
                    .reduce((a, b) -> a + "\n\n" + b)
                    .orElse("");
            if (fullContent.isBlank()) {
                continue;
            }

            // Re-chunk using Phase 2 SectionAware / FaqPair strategies so related lists stay intact
            chunkRepository.deleteAll(existing);
            chunkRepository.flush();

            List<ChunkDraft> drafts = documentChunkerFactory.chunkDocument(doc.getSourceType(), doc.getTitle(), fullContent);
            List<KnowledgeChunkEntity> freshChunks = new ArrayList<>();
            for (int i = 0; i < drafts.size(); i++) {
                ChunkDraft draft = drafts.get(i);
                freshChunks.add(chunkRepository.save(KnowledgeChunkEntity.builder()
                        .id(UUID.randomUUID())
                        .documentId(doc.getId())
                        .chunkIndex(i + 1)
                        .visibilityScope(doc.getVisibilityScope())
                        .sectionHeading(draft.sectionHeading())
                        .content(draft.content())
                        .tokenCount(draft.estimatedTokens())
                        .build()));
            }
            chunkRepository.flush();
            rechunkedDocs++;

            for (KnowledgeChunkEntity chunkEntity : freshChunks) {
                String textToEmbed = (doc.getTitle() + " "
                        + (chunkEntity.getSectionHeading() != null ? chunkEntity.getSectionHeading() : "")
                        + "\n" + chunkEntity.getContent()).trim();
                if (hybridRrfRagRetrievalService.indexChunkEmbedding(tenantSchema, chunkEntity.getId(), textToEmbed)) {
                    indexedChunks++;
                }
            }
        }

        evictTenantAiCache(principal);
        return java.util.Map.of(
                "tenantSchema", tenantSchema != null ? tenantSchema : "",
                "rechunkedDocuments", rechunkedDocs,
                "indexedChunks", indexedChunks
        );
    }

    @Transactional
    public KnowledgeDocumentDto updateDocumentStatus(TenantJwtPrincipal principal, UUID docId, String status) {
        KnowledgeDocumentEntity doc = documentRepository.findById(docId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge document not found."));
        doc.setStatus("ARCHIVED".equalsIgnoreCase(status) ? "ARCHIVED" : "PUBLISHED");
        KnowledgeDocumentDto dto = toDocDto(documentRepository.save(doc));
        evictTenantAiCache(principal);
        return dto;
    }

    @Transactional(readOnly = true)
    public List<OrganizationToolDto> listTools(TenantJwtPrincipal principal) {
        return toolRepository.findAllByOrderByCategoryAscToolNameAsc().stream()
                .map(this::toToolDto)
                .toList();
    }

    @Transactional
    public OrganizationToolDto createTool(TenantJwtPrincipal principal, CreateToolRequestDto req) {
        String toolName = req.getToolName().trim().toLowerCase().replaceAll("[^a-z0-9_]", "_");
        OrganizationToolEntity saved = toolRepository.save(OrganizationToolEntity.builder()
                .id(UUID.randomUUID())
                .toolName(toolName)
                .category(req.getCategory().trim().toUpperCase())
                .riskLevel(req.getRiskLevel().trim().toUpperCase())
                .requiresConfirmation(Boolean.TRUE.equals(req.getRequiresConfirmation()))
                .isEnabled(true)
                .build());
        evictTenantAiCache(principal);
        return toToolDto(saved);
    }

    @Transactional
    public OrganizationToolDto updateToolPolicy(TenantJwtPrincipal principal, UUID toolId, UpdateToolPolicyRequestDto req) {
        OrganizationToolEntity tool = toolRepository.findById(toolId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Organization tool not found."));
        tool.setRiskLevel(req.getRiskLevel().trim().toUpperCase());
        tool.setRequiresConfirmation(req.getRequiresConfirmation());
        tool.setIsEnabled(req.getIsEnabled());
        OrganizationToolDto dto = toToolDto(toolRepository.save(tool));
        evictTenantAiCache(principal);
        return dto;
    }

    private void evictTenantAiCache(TenantJwtPrincipal principal) {
        aiOrchestrationService.evictTenantCache(resolveTenantSchema(principal));
    }

    private String resolveTenantSchema(TenantJwtPrincipal principal) {
        return (principal != null && principal.getTenantSchema() != null && !principal.getTenantSchema().isBlank())
                ? principal.getTenantSchema()
                : TenantContextHolder.getTenantSchema();
    }

    @Transactional(readOnly = true)
    public List<ToolExecutionSummaryDto> listToolExecutions(TenantJwtPrincipal principal) {
        return toolExecutionRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 50)).stream()
                .map(e -> ToolExecutionSummaryDto.builder()
                        .id(e.getId())
                        .conversationId(e.getConversationId())
                        .toolName(e.getToolName())
                        .status(e.getStatus())
                        .latencyMs(e.getLatencyMs())
                        .traceId(e.getTraceId())
                        .createdAtUtc(e.getCreatedAt() != null ? e.getCreatedAt().toString() : null)
                        .build())
                .toList();
    }

    private AiAgentSummaryDto toAgentDto(AiAgentEntity a) {
        List<AiConfigVersionDto> versions = configVersionRepository.findByAiAgentIdOrderByVersionNumberDesc(a.getId())
                .stream()
                .map(v -> AiConfigVersionDto.builder()
                        .id(v.getId())
                        .versionNumber(v.getVersionNumber())
                        .modelProvider(v.getModelProvider())
                        .modelName(v.getModelName())
                        .confidenceThreshold(v.getConfidenceThreshold())
                        .maxClarificationTurns(v.getMaxClarificationTurns())
                        .systemInstructions(v.getSystemInstructions())
                        .createdAtUtc(v.getCreatedAt() != null ? v.getCreatedAt().toString() : null)
                        .build())
                .toList();

        AiConfigVersionDto activeCfg = versions.stream()
                .filter(v -> v.getVersionNumber().equals(a.getActiveVersionNumber()))
                .findFirst().orElse(versions.isEmpty() ? null : versions.get(0));

        return AiAgentSummaryDto.builder()
                .id(a.getId())
                .name(a.getName())
                .personaTone(a.getPersonaTone())
                .defaultLanguage(a.getDefaultLanguage())
                .activeVersionNumber(a.getActiveVersionNumber())
                .isActive(a.getIsActive())
                .activeConfig(activeCfg)
                .versions(versions)
                .build();
    }

    private KnowledgeDocumentDto toDocDto(KnowledgeDocumentEntity d) {
        return KnowledgeDocumentDto.builder()
                .id(d.getId())
                .title(d.getTitle())
                .sourceType(d.getSourceType())
                .visibilityScope(d.getVisibilityScope())
                .status(d.getStatus())
                .activeVersion(d.getActiveVersion())
                .chunkCount((int) chunkRepository.countByDocumentId(d.getId()))
                .createdAtUtc(d.getCreatedAt() != null ? d.getCreatedAt().toString() : null)
                .build();
    }

    private OrganizationToolDto toToolDto(OrganizationToolEntity t) {
        return OrganizationToolDto.builder()
                .id(t.getId())
                .toolName(t.getToolName())
                .category(t.getCategory())
                .riskLevel(t.getRiskLevel())
                .requiresConfirmation(t.getRequiresConfirmation())
                .isEnabled(t.getIsEnabled())
                .createdAtUtc(t.getCreatedAt() != null ? t.getCreatedAt().toString() : null)
                .build();
    }
}
