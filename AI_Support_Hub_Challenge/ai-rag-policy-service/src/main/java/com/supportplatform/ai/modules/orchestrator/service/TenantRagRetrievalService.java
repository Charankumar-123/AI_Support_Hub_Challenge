package com.supportplatform.ai.modules.orchestrator.service;

import com.supportplatform.ai.global.multitenancy.TenantContextHolder;
import com.supportplatform.ai.modules.orchestrator.rag.HybridRrfRagRetrievalService;
import com.supportplatform.ai.modules.studio.entity.KnowledgeChunkEntity;
import com.supportplatform.ai.modules.studio.entity.KnowledgeDocumentEntity;
import com.supportplatform.ai.modules.studio.repository.KnowledgeChunkRepository;
import com.supportplatform.ai.modules.studio.repository.KnowledgeDocumentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Retrieves top-K tenant-isolated PUBLISHED PUBLIC_CUSTOMER knowledge chunks for RAG grounding.
 * Incorporates parent document sourceType (POLICY_DOC, FAQ, SOP, MARKDOWN, URL) for ranking
 * and structured context labeling.
 */
@Service
public class TenantRagRetrievalService {

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "have", "what", "when",
            "where", "your", "please", "help", "need", "want", "about", "can", "you", "how"
    );

    private final KnowledgeChunkRepository chunkRepository;
    private final KnowledgeDocumentRepository documentRepository;
    private final HybridRrfRagRetrievalService hybridRrfRagRetrievalService;

    @Autowired
    public TenantRagRetrievalService(
            KnowledgeChunkRepository chunkRepository,
            KnowledgeDocumentRepository documentRepository,
            HybridRrfRagRetrievalService hybridRrfRagRetrievalService) {
        this.chunkRepository = chunkRepository;
        this.documentRepository = documentRepository;
        this.hybridRrfRagRetrievalService = hybridRrfRagRetrievalService;
    }

    public TenantRagRetrievalService(
            KnowledgeChunkRepository chunkRepository,
            KnowledgeDocumentRepository documentRepository) {
        this(chunkRepository, documentRepository, null);
    }

    @Transactional(readOnly = true)
    public List<String> retrieveRelevantPublicChunks(String customerQuery, int topK) {
        if (customerQuery == null || customerQuery.isBlank()) {
            return List.of();
        }
        String tenantSchema = TenantContextHolder.getTenantSchema();
        if (hybridRrfRagRetrievalService != null && tenantSchema != null && !tenantSchema.isBlank()) {
            List<String> hybridHits = hybridRrfRagRetrievalService.retrieveHybridTopK(tenantSchema, customerQuery, topK);
            if (!hybridHits.isEmpty()) {
                return hybridHits;
            }
        }
        Map<UUID, KnowledgeDocumentEntity> publishedPublicDocs = documentRepository
                .findByStatusIgnoreCaseAndVisibilityScopeIgnoreCaseOrderByCreatedAtDesc(
                        "PUBLISHED", "PUBLIC_CUSTOMER", PageRequest.of(0, 100))
                .stream()
                .collect(Collectors.toMap(KnowledgeDocumentEntity::getId, Function.identity(), (a, b) -> a));

        if (publishedPublicDocs.isEmpty()) {
            return List.of();
        }

        List<KnowledgeChunkEntity> chunks = chunkRepository
                .findByDocumentIdInAndVisibilityScopeOrderByCreatedAtDesc(
                        publishedPublicDocs.keySet(), "PUBLIC_CUSTOMER", PageRequest.of(0, 250));
        if (chunks.isEmpty()) {
            return List.of();
        }

        Set<String> queryTokens = tokenize(customerQuery);
        if (queryTokens.isEmpty()) {
            return List.of();
        }
        return chunks.stream()
                .map(chunk -> {
                    KnowledgeDocumentEntity doc = publishedPublicDocs.get(chunk.getDocumentId());
                    int s = score(queryTokens, doc, chunk.getContent());
                    return new ScoredChunk(formatChunk(doc, chunk.getContent()), s);
                })
                .filter(sc -> sc.score() > 0)
                .sorted(Comparator.comparingInt(ScoredChunk::score).reversed())
                .limit(Math.max(1, topK))
                .map(ScoredChunk::content)
                .toList();
    }

    private String formatChunk(KnowledgeDocumentEntity doc, String content) {
        if (doc == null) {
            return content;
        }
        return "[" + doc.getSourceType() + " · " + doc.getTitle() + "] " + content;
    }

    private Set<String> tokenize(String text) {
        return Arrays.stream(text.toLowerCase().split("[^a-z0-9]+"))
                .filter(token -> token.length() >= 3 && !STOP_WORDS.contains(token))
                .map(this::normalizeToken)
                .filter(token -> token.length() >= 3)
                .collect(Collectors.toSet());
    }

    private String normalizeToken(String token) {
        if (token.length() > 5 && token.endsWith("ies")) {
            return token.substring(0, token.length() - 3) + "y";
        }
        if (token.length() > 4 && token.endsWith("es") && !token.endsWith("ses")) {
            return token.substring(0, token.length() - 2);
        }
        if (token.length() > 4 && token.endsWith("s") && !token.endsWith("ss")) {
            return token.substring(0, token.length() - 1);
        }
        return token;
    }

    private int score(Set<String> queryTokens, KnowledgeDocumentEntity doc, String content) {
        if (content == null || content.isBlank() || queryTokens.isEmpty()) {
            return 0;
        }
        String lowerContent = content.toLowerCase();
        String lowerTitle = doc != null && doc.getTitle() != null ? doc.getTitle().toLowerCase() : "";
        int hits = 0;
        for (String token : queryTokens) {
            if (lowerContent.contains(token)) hits += 2;
            if (lowerTitle.contains(token)) hits += 3;
        }
        // Slight priority boost for authoritative POLICY_DOC and FAQ sources when matched
        if (hits > 0 && doc != null) {
            String st = doc.getSourceType();
            if ("POLICY_DOC".equalsIgnoreCase(st) || "FAQ".equalsIgnoreCase(st)) {
                hits += 1;
            }
        }
        return hits;
    }

    private record ScoredChunk(String content, int score) {}
}
