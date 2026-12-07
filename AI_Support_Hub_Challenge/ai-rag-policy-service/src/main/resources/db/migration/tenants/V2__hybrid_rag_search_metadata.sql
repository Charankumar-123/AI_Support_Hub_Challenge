-- ============================================================================
-- Tenant-Isolated Hybrid RAG Metadata & Native PostgreSQL Full-Text Search
-- Additive, zero-downtime migration executed per tenant_<key> schema.
-- Note: pgvector embedding column & HNSW index are provisioned automatically
-- by TenantFlywayMigrationRunner whenever the pgvector extension is installed.
-- ============================================================================

ALTER TABLE knowledge_chunks
    ADD COLUMN IF NOT EXISTS section_heading VARCHAR(255);

ALTER TABLE knowledge_chunks
    ADD COLUMN IF NOT EXISTS search_tsv TSVECTOR GENERATED ALWAYS AS (
        to_tsvector('english', coalesce(section_heading, '') || ' ' || coalesce(content, ''))
    ) STORED;

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_tsv
    ON knowledge_chunks USING GIN (search_tsv);

ALTER TABLE organization_tools
    ADD COLUMN IF NOT EXISTS input_schema_json TEXT;
