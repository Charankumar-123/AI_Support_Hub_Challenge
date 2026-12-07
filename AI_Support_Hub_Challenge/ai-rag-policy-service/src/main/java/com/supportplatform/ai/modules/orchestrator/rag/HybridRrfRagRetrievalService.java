package com.supportplatform.ai.modules.orchestrator.rag;

import com.supportplatform.ai.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.ai.modules.orchestrator.embedding.EmbeddingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Multi-tenant Hybrid RAG Retrieval Service using Reciprocal Rank Fusion (RRF):
 *   1. Semantic pgvector cosine similarity (tenant_<key>.knowledge_chunks.embedding)
 *   2. PostgreSQL native Full-Text Search (tenant_<key>.knowledge_chunks.search_tsv GIN index)
 * Gracefully degrades to FTS-only if pgvector or an embedding model is unavailable.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HybridRrfRagRetrievalService {

    private static final double RRF_K = 60.0;
    private static final double MAX_COSINE_DISTANCE = 0.68;
    private static final Pattern VALID_TENANT_SCHEMA = Pattern.compile("^tenant_[a-z][a-z0-9_]{2,30}$");

    private final JdbcTemplate jdbcTemplate;
    private final TenantFlywayMigrationRunner migrationRunner;
    private final EmbeddingService embeddingService;

    public List<String> retrieveHybridTopK(String tenantSchema, String query, int topK) {
        if (tenantSchema == null || !VALID_TENANT_SCHEMA.matcher(tenantSchema).matches()
                || query == null || query.isBlank()) {
            return List.of();
        }
        int candidateLimit = Math.max(8, topK * 3);
        List<RankedChunk> vectorHits = searchByVector(tenantSchema, query, candidateLimit);
        List<RankedChunk> ftsHits = searchByFullText(tenantSchema, query, candidateLimit);

        if (vectorHits.isEmpty() && ftsHits.isEmpty()) {
            return List.of();
        }
        return fuseWithRrf(vectorHits, ftsHits, topK);
    }

    /**
     * Pure Reciprocal Rank Fusion (RRF) across ranked candidate lists (unit-testable without DB).
     */
    public List<String> fuseWithRrf(List<RankedChunk> semanticList, List<RankedChunk> ftsList, int topK) {
        Map<UUID, Double> rrfScores = new LinkedHashMap<>();
        Map<UUID, String> contentById = new LinkedHashMap<>();

        accumulateRrf(semanticList, 1.2, rrfScores, contentById);
        accumulateRrf(ftsList, 1.0, rrfScores, contentById);

        return rrfScores.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(Math.max(1, topK))
                .map(e -> contentById.get(e.getKey()))
                .toList();
    }

    public boolean indexChunkEmbedding(String tenantSchema, UUID chunkId, String textToEmbed) {
        if (!migrationRunner.isPgVectorAvailable()
                || tenantSchema == null || !VALID_TENANT_SCHEMA.matcher(tenantSchema).matches()
                || chunkId == null || textToEmbed == null || textToEmbed.isBlank()) {
            return false;
        }
        float[] vec = embeddingService.embedDocumentText(textToEmbed);
        String literal = embeddingService.toPgVectorLiteral(vec);
        if (literal == null) {
            return false;
        }
        try {
            String sql = "UPDATE \"" + tenantSchema + "\".knowledge_chunks "
                    + "SET embedding = CAST(? AS public.vector) WHERE id = ?";
            int updated = jdbcTemplate.update(sql, literal, chunkId);
            return updated > 0;
        } catch (Exception ex) {
            log.debug("Failed to store embedding for chunk {} in {}: {}", chunkId, tenantSchema, ex.getMessage());
            return false;
        }
    }

    public int reindexMissingEmbeddings(String tenantSchema) {
        if (!migrationRunner.isPgVectorAvailable()
                || tenantSchema == null || !VALID_TENANT_SCHEMA.matcher(tenantSchema).matches()) {
            return 0;
        }
        String selectSql = "SELECT c.id, d.title, c.section_heading, c.content "
                + "FROM \"" + tenantSchema + "\".knowledge_chunks c "
                + "JOIN \"" + tenantSchema + "\".knowledge_documents d ON d.id = c.document_id "
                + "WHERE d.status = 'PUBLISHED' "
                + "ORDER BY c.created_at DESC LIMIT 500";
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(selectSql);
        int indexed = 0;
        for (Map<String, Object> row : rows) {
            UUID chunkId = (UUID) row.get("id");
            String title = String.valueOf(row.getOrDefault("title", ""));
            String heading = row.get("section_heading") != null ? String.valueOf(row.get("section_heading")) : "";
            String content = String.valueOf(row.getOrDefault("content", ""));
            String text = (title + " " + heading + "\n" + content).trim();
            if (indexChunkEmbedding(tenantSchema, chunkId, text)) {
                indexed++;
            }
        }
        return indexed;
    }

    private List<RankedChunk> searchByVector(String tenantSchema, String query, int limit) {
        if (!migrationRunner.isPgVectorAvailable()) {
            return List.of();
        }
        float[] queryVec = embeddingService.embedQuery(query);
        String literal = embeddingService.toPgVectorLiteral(queryVec);
        if (literal == null) {
            return List.of();
        }
        try {
            String sql = "SELECT c.id, d.source_type, d.title, c.section_heading, c.content, "
                    + "(c.embedding OPERATOR(public.<=>) CAST(? AS public.vector)) AS dist "
                    + "FROM \"" + tenantSchema + "\".knowledge_chunks c "
                    + "JOIN \"" + tenantSchema + "\".knowledge_documents d ON d.id = c.document_id "
                    + "WHERE d.status = 'PUBLISHED' "
                    + "  AND d.visibility_scope = 'PUBLIC_CUSTOMER' "
                    + "  AND c.visibility_scope = 'PUBLIC_CUSTOMER' "
                    + "  AND c.embedding IS NOT NULL "
                    + "  AND (c.embedding OPERATOR(public.<=>) CAST(? AS public.vector)) <= ? "
                    + "ORDER BY dist ASC LIMIT ?";
            return jdbcTemplate.query(sql, (rs, rowNum) -> {
                UUID id = UUID.fromString(rs.getString("id"));
                String formatted = formatChunk(
                        rs.getString("source_type"),
                        rs.getString("title"),
                        rs.getString("section_heading"),
                        rs.getString("content"));
                double sim = 1.0 - rs.getDouble("dist");
                return new RankedChunk(id, formatted, sim);
            }, literal, literal, MAX_COSINE_DISTANCE, limit);
        } catch (Exception ex) {
            log.debug("pgvector search skipped for {}: {}", tenantSchema, ex.getMessage());
            return List.of();
        }
    }

    private List<RankedChunk> searchByFullText(String tenantSchema, String query, int limit) {
        try {
            String sql = "SELECT c.id, d.source_type, d.title, c.section_heading, c.content, "
                    + "ts_rank_cd(c.search_tsv, plainto_tsquery('english', ?)) AS rank_score "
                    + "FROM \"" + tenantSchema + "\".knowledge_chunks c "
                    + "JOIN \"" + tenantSchema + "\".knowledge_documents d ON d.id = c.document_id "
                    + "WHERE d.status = 'PUBLISHED' "
                    + "  AND d.visibility_scope = 'PUBLIC_CUSTOMER' "
                    + "  AND c.visibility_scope = 'PUBLIC_CUSTOMER' "
                    + "  AND c.search_tsv @@ plainto_tsquery('english', ?) "
                    + "ORDER BY rank_score DESC LIMIT ?";
            return jdbcTemplate.query(sql, (rs, rowNum) -> {
                UUID id = UUID.fromString(rs.getString("id"));
                String formatted = formatChunk(
                        rs.getString("source_type"),
                        rs.getString("title"),
                        rs.getString("section_heading"),
                        rs.getString("content"));
                return new RankedChunk(id, formatted, rs.getDouble("rank_score"));
            }, query, query, limit);
        } catch (Exception ex) {
            log.debug("PostgreSQL FTS search skipped for {}: {}", tenantSchema, ex.getMessage());
            return List.of();
        }
    }

    private void accumulateRrf(
            List<RankedChunk> ranked,
            double weight,
            Map<UUID, Double> scores,
            Map<UUID, String> contentById) {
        if (ranked == null) return;
        for (int i = 0; i < ranked.size(); i++) {
            RankedChunk item = ranked.get(i);
            double contribution = weight / (RRF_K + (i + 1));
            scores.merge(item.chunkId(), contribution, Double::sum);
            contentById.putIfAbsent(item.chunkId(), item.formattedContent());
        }
    }

    private String formatChunk(String sourceType, String title, String sectionHeading, String content) {
        String header = (sectionHeading != null && !sectionHeading.isBlank() && !sectionHeading.equalsIgnoreCase(title))
                ? sourceType + " · " + title + " — " + sectionHeading
                : sourceType + " · " + title;
        return "[" + header + "] " + content;
    }
}
