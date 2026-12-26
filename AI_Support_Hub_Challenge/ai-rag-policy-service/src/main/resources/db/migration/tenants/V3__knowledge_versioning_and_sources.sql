-- ============================================================================
-- V3: Phase 6 Knowledge Base Versioning & Multi-Format Ingestion Metadata
-- Executed per tenant_<key> schema in ai_knowledge_db.
-- ============================================================================

ALTER TABLE knowledge_documents
    ADD COLUMN IF NOT EXISTS original_filename VARCHAR(255);

ALTER TABLE knowledge_documents
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE TABLE IF NOT EXISTS knowledge_document_versions (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES knowledge_documents(id) ON DELETE CASCADE,
    version_number INT NOT NULL,
    title VARCHAR(255) NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    original_filename VARCHAR(255),
    content_text TEXT NOT NULL,
    content_hash VARCHAR(64) NOT NULL,
    chunk_count INT NOT NULL DEFAULT 0,
    created_by_name VARCHAR(160),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_kb_doc_version UNIQUE (document_id, version_number)
);

CREATE INDEX IF NOT EXISTS idx_kb_doc_versions_doc
    ON knowledge_document_versions(document_id, version_number DESC);
