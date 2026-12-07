package com.supportplatform.ai.modules.orchestrator.rag;

import com.supportplatform.ai.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.ai.modules.orchestrator.embedding.EmbeddingProviderStrategy;
import com.supportplatform.ai.modules.orchestrator.embedding.EmbeddingService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HybridRrfRagRetrievalServiceTest {

    @Test
    void rrfFusionRanksChunksAgreedByBothSemanticAndFtsHighest() {
        HybridRrfRagRetrievalService service = new HybridRrfRagRetrievalService(
                mock(JdbcTemplate.class),
                mock(TenantFlywayMigrationRunner.class),
                new EmbeddingService(List.of()));

        UUID sharedId = UUID.randomUUID();
        UUID semanticOnlyId = UUID.randomUUID();
        UUID ftsOnlyId = UUID.randomUUID();

        List<RankedChunk> semantic = List.of(
                new RankedChunk(semanticOnlyId, "[FAQ · Semantic Only] Semantic hit", 0.92),
                new RankedChunk(sharedId, "[POLICY · Shared] Consensus hit", 0.89)
        );
        List<RankedChunk> fts = List.of(
                new RankedChunk(ftsOnlyId, "[SOP · FTS Only] Keyword hit", 0.80),
                new RankedChunk(sharedId, "[POLICY · Shared] Consensus hit", 0.75)
        );

        List<String> fused = service.fuseWithRrf(semantic, fts, 3);

        assertThat(fused).hasSize(3);
        assertThat(fused.get(0)).isEqualTo("[POLICY · Shared] Consensus hit");
    }

    @Test
    void rejectsInvalidTenantSchemaIdentifiersBeforeTouchingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        HybridRrfRagRetrievalService service = new HybridRrfRagRetrievalService(
                jdbc, mock(TenantFlywayMigrationRunner.class), new EmbeddingService(List.of()));

        assertThat(service.retrieveHybridTopK("public; DROP TABLE users;--", "refund", 4)).isEmpty();
        assertThat(service.retrieveHybridTopK("public", "refund", 4)).isEmpty();
        verifyNoInteractions(jdbc);
    }

    @Test
    void embeddingServiceCachesQueriesAndFormatsPgVectorLiteral() {
        EmbeddingProviderStrategy strategy = mock(EmbeddingProviderStrategy.class);
        when(strategy.isConfigured()).thenReturn(true);
        when(strategy.embed("pet policy")).thenReturn(new float[]{0.1f, -0.25f, 0.5f});

        EmbeddingService embeddingService = new EmbeddingService(List.of(strategy));

        float[] first = embeddingService.embedQuery("pet policy");
        float[] second = embeddingService.embedQuery("  PET POLICY ");

        assertThat(first).containsExactly(0.1f, -0.25f, 0.5f);
        assertThat(second).containsExactly(0.1f, -0.25f, 0.5f);
        assertThat(embeddingService.toPgVectorLiteral(first)).isEqualTo("[0.1,-0.25,0.5]");
        verify(strategy, times(1)).embed("pet policy");
    }
}
