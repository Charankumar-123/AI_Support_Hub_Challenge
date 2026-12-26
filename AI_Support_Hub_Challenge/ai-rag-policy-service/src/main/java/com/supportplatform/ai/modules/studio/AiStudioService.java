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
import com.supportplatform.ai.modules.studio.AiStudioDtos.KnowledgeDocumentVersionDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.OrganizationToolDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.PublishAiConfigVersionRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.ToolExecutionSummaryDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.UpdateToolPolicyRequestDto;
import com.supportplatform.ai.modules.studio.entity.AiAgentEntity;
import com.supportplatform.ai.modules.studio.entity.AiConfigVersionEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeChunkEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentVersionEntity;
import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;
import com.supportplatform.ai.modules.studio.repository.AiAgentRepository;
import com.supportplatform.ai.modules.studio.repository.AiConfigVersionRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeChunkRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentVersionRepository;
import com.supportplatform.ai.modules.studio.repository.OrganizationToolRepository;
import com.supportplatform.ai.modules.studio.repository.ToolExecutionRepository;
import com.supportplatform.ai.modules.studio.service.DocumentTextExtractorService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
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
            "POLICY_DOC", "FAQ", "PRODUCT_MANUAL", "MARKDOWN", "SOP", "TXT", "URL"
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

    @Autowired(required = false)
    private KnowledgeDocumentVersionRepository documentVersionRepository;

    @Autowired(required = false)
    private DocumentTextExtractorService documentTextExtractorService;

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
                        .sectionHeading(c.getSectionHeading())
                        .content(c.getContent())
                        .tokenCount(c.getTokenCount())
                        .build())
                .toList();
    }

    @Transactional
    public KnowledgeDocumentDto createDocument(TenantJwtPrincipal principal, CreateKnowledgeDocRequestDto req) {
        return createDocumentInternal(principal, req, null);
    }

    @Transactional
    public KnowledgeDocumentDto uploadDocumentFile(
            TenantJwtPrincipal principal,
            MultipartFile file,
            String titleOverride,
            String sourceTypeOverride,
            String visibilityScopeOverride,
            UUID existingDocumentId) {
        DocumentTextExtractorService extractor = documentTextExtractorService != null
                ? documentTextExtractorService
                : new DocumentTextExtractorService();
        var extracted = extractor.extract(file);

        String title = (titleOverride != null && !titleOverride.isBlank())
                ? titleOverride.trim()
                : extracted.inferredTitle();
        String sourceType = (sourceTypeOverride != null && !sourceTypeOverride.isBlank())
                ? sourceTypeOverride.trim().toUpperCase()
                : "POLICY_DOC";
        String scope = "INTERNAL_AGENT_ONLY".equalsIgnoreCase(visibilityScopeOverride)
                ? "INTERNAL_AGENT_ONLY"
                : "PUBLIC_CUSTOMER";

        CreateKnowledgeDocRequestDto req = CreateKnowledgeDocRequestDto.builder()
                .title(title)
                .sourceType(sourceType)
                .visibilityScope(scope)
                .content(extracted.extractedText())
                .build();

        if (existingDocumentId != null) {
            return publishDocumentNewVersion(principal, existingDocumentId, req, extracted.originalFilename());
        }
        return createDocumentInternal(principal, req, extracted.originalFilename());
    }

    private KnowledgeDocumentDto createDocumentInternal(
            TenantJwtPrincipal principal,
            CreateKnowledgeDocRequestDto req,
            String originalFilename) {
        UUID docId = UUID.randomUUID();
        String scope = "INTERNAL_AGENT_ONLY".equalsIgnoreCase(req.getVisibilityScope())
                ? "INTERNAL_AGENT_ONLY" : "PUBLIC_CUSTOMER";
        String rawType = req.getSourceType() != null ? req.getSourceType().trim().toUpperCase() : "POLICY_DOC";
        String sourceType = ALLOWED_SOURCE_TYPES.contains(rawType) ? rawType : "POLICY_DOC";
        String cleanTitle = req.getTitle().trim();
        String cleanContent = req.getContent().trim();

        KnowledgeDocumentEntity saved = documentRepository.save(KnowledgeDocumentEntity.builder()
                .id(docId)
                .title(cleanTitle)
                .sourceType(sourceType)
                .visibilityScope(scope)
                .status("PUBLISHED")
                .activeVersion(1)
                .originalFilename(originalFilename)
                .updatedAt(Instant.now())
                .build());

        int chunkCount = replaceAndIndexChunks(principal, saved, cleanTitle, sourceType, scope, cleanContent);
        recordDocumentVersionSnapshot(principal, saved, 1, cleanTitle, sourceType, originalFilename, cleanContent, chunkCount);

        evictTenantAiCache(principal);
        return toDocDto(saved);
    }

    @Transactional
    public KnowledgeDocumentDto publishDocumentNewVersion(
            TenantJwtPrincipal principal,
            UUID docId,
            CreateKnowledgeDocRequestDto req,
            String originalFilename) {
        KnowledgeDocumentEntity doc = documentRepository.findById(docId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge document not found."));

        int maxVersion = documentVersionRepository != null
                ? documentVersionRepository.findTopByDocumentIdOrderByVersionNumberDesc(docId)
                        .map(KnowledgeDocumentVersionEntity::getVersionNumber)
                        .orElse(doc.getActiveVersion() != null ? doc.getActiveVersion() : 1)
                : (doc.getActiveVersion() != null ? doc.getActiveVersion() : 1);
        int nextVersion = maxVersion + 1;

        String scope = (req.getVisibilityScope() != null && !req.getVisibilityScope().isBlank())
                ? ("INTERNAL_AGENT_ONLY".equalsIgnoreCase(req.getVisibilityScope()) ? "INTERNAL_AGENT_ONLY" : "PUBLIC_CUSTOMER")
                : doc.getVisibilityScope();
        String rawType = (req.getSourceType() != null && !req.getSourceType().isBlank())
                ? req.getSourceType().trim().toUpperCase()
                : doc.getSourceType();
        String sourceType = ALLOWED_SOURCE_TYPES.contains(rawType) ? rawType : doc.getSourceType();
        String cleanTitle = (req.getTitle() != null && !req.getTitle().isBlank()) ? req.getTitle().trim() : doc.getTitle();
        String cleanContent = req.getContent().trim();
        String effectiveFilename = originalFilename != null ? originalFilename : doc.getOriginalFilename();

        doc.setTitle(cleanTitle);
        doc.setSourceType(sourceType);
        doc.setVisibilityScope(scope);
        doc.setStatus("PUBLISHED");
        doc.setActiveVersion(nextVersion);
        doc.setOriginalFilename(effectiveFilename);
        doc.setUpdatedAt(Instant.now());
        KnowledgeDocumentEntity saved = documentRepository.save(doc);

        int chunkCount = replaceAndIndexChunks(principal, saved, cleanTitle, sourceType, scope, cleanContent);
        recordDocumentVersionSnapshot(principal, saved, nextVersion, cleanTitle, sourceType, effectiveFilename, cleanContent, chunkCount);

        evictTenantAiCache(principal);
        return toDocDto(saved);
    }

    @Transactional(readOnly = true)
    public List<KnowledgeDocumentVersionDto> listDocumentVersions(TenantJwtPrincipal principal, UUID docId) {
        KnowledgeDocumentEntity doc = documentRepository.findById(docId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge document not found."));

        if (documentVersionRepository != null) {
            List<KnowledgeDocumentVersionEntity> versions = documentVersionRepository.findByDocumentIdOrderByVersionNumberDesc(docId);
            if (!versions.isEmpty()) {
                return versions.stream()
                        .map(v -> KnowledgeDocumentVersionDto.builder()
                                .id(v.getId())
                                .documentId(v.getDocumentId())
                                .versionNumber(v.getVersionNumber())
                                .title(v.getTitle())
                                .sourceType(v.getSourceType())
                                .originalFilename(v.getOriginalFilename())
                                .contentHash(v.getContentHash())
                                .chunkCount(v.getChunkCount())
                                .createdByName(v.getCreatedByName())
                                .createdAtUtc(v.getCreatedAt() != null ? v.getCreatedAt().toString() : null)
                                .build())
                        .toList();
            }
        }
        return List.of(KnowledgeDocumentVersionDto.builder()
                .id(doc.getId())
                .documentId(doc.getId())
                .versionNumber(doc.getActiveVersion() != null ? doc.getActiveVersion() : 1)
                .title(doc.getTitle())
                .sourceType(doc.getSourceType())
                .originalFilename(doc.getOriginalFilename())
                .contentHash("legacy")
                .chunkCount((int) chunkRepository.countByDocumentId(doc.getId()))
                .createdByName("System")
                .createdAtUtc(doc.getCreatedAt() != null ? doc.getCreatedAt().toString() : null)
                .build());
    }

    @Transactional
    public KnowledgeDocumentDto rollbackDocumentVersion(
            TenantJwtPrincipal principal, UUID docId, int targetVersionNumber) {
        if (documentVersionRepository == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document versioning repository unavailable.");
        }
        KnowledgeDocumentEntity doc = documentRepository.findById(docId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge document not found."));
        KnowledgeDocumentVersionEntity target = documentVersionRepository
                .findByDocumentIdAndVersionNumber(docId, targetVersionNumber)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Document version v" + targetVersionNumber + " not found."));

        doc.setTitle(target.getTitle());
        doc.setSourceType(target.getSourceType());
        doc.setOriginalFilename(target.getOriginalFilename());
        doc.setActiveVersion(target.getVersionNumber());
        doc.setStatus("PUBLISHED");
        doc.setUpdatedAt(Instant.now());
        KnowledgeDocumentEntity saved = documentRepository.save(doc);

        replaceAndIndexChunks(
                principal,
                saved,
                target.getTitle(),
                target.getSourceType(),
                doc.getVisibilityScope(),
                target.getContentText());

        evictTenantAiCache(principal);
        return toDocDto(saved);
    }

    private int replaceAndIndexChunks(
            TenantJwtPrincipal principal,
            KnowledgeDocumentEntity doc,
            String title,
            String sourceType,
            String scope,
            String content) {
        List<KnowledgeChunkEntity> existing = chunkRepository.findByDocumentIdOrderByChunkIndexAsc(doc.getId());
        if (!existing.isEmpty()) {
            chunkRepository.deleteAll(existing);
            chunkRepository.flush();
        }
        List<ChunkDraft> chunks = documentChunkerFactory.chunkDocument(sourceType, title, content);
        String tenantSchema = resolveTenantSchema(principal);
        List<KnowledgeChunkEntity> savedChunks = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            ChunkDraft draft = chunks.get(i);
            savedChunks.add(chunkRepository.save(KnowledgeChunkEntity.builder()
                    .id(UUID.randomUUID())
                    .documentId(doc.getId())
                    .chunkIndex(i + 1)
                    .visibilityScope(scope)
                    .sectionHeading(draft.sectionHeading())
                    .content(draft.content())
                    .tokenCount(draft.estimatedTokens())
                    .build()));
        }
        chunkRepository.flush();
        for (KnowledgeChunkEntity chunkEntity : savedChunks) {
            String textToEmbed = (title + " "
                    + (chunkEntity.getSectionHeading() != null ? chunkEntity.getSectionHeading() : "")
                    + "\n" + chunkEntity.getContent()).trim();
            hybridRrfRagRetrievalService.indexChunkEmbedding(tenantSchema, chunkEntity.getId(), textToEmbed);
        }
        return savedChunks.size();
    }

    private void recordDocumentVersionSnapshot(
            TenantJwtPrincipal principal,
            KnowledgeDocumentEntity doc,
            int versionNumber,
            String title,
            String sourceType,
            String originalFilename,
            String contentText,
            int chunkCount) {
        if (documentVersionRepository == null) {
            return;
        }
        String actorName = (principal != null && principal.getFullName() != null && !principal.getFullName().isBlank())
                ? principal.getFullName()
                : (principal != null && principal.getEmail() != null ? principal.getEmail() : "Admin");
        documentVersionRepository.save(KnowledgeDocumentVersionEntity.builder()
                .id(UUID.randomUUID())
                .documentId(doc.getId())
                .versionNumber(versionNumber)
                .title(title)
                .sourceType(sourceType)
                .originalFilename(originalFilename)
                .contentText(contentText)
                .contentHash(sha256Hex(contentText))
                .chunkCount(chunkCount)
                .createdByName(actorName)
                .build());
    }

    private String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest((text != null ? text : "").getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return "hash_unavailable";
        }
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
                .originalFilename(d.getOriginalFilename())
                .chunkCount((int) chunkRepository.countByDocumentId(d.getId()))
                .createdAtUtc(d.getCreatedAt() != null ? d.getCreatedAt().toString() : null)
                .updatedAtUtc(d.getUpdatedAt() != null ? d.getUpdatedAt().toString() : null)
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
