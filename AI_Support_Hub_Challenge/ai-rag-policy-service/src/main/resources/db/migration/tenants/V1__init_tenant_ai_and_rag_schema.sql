-- ============================================================================
-- Tenant-Isolated AI, RAG Knowledge Base, Policy & Workflow Schema (tenant_<id>)
-- Migrated programmatically into each tenant_<key> schema in ai_knowledge_db.
-- ============================================================================

CREATE TABLE IF NOT EXISTS ai_agents (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    persona_tone VARCHAR(64) NOT NULL DEFAULT 'PROFESSIONAL_EMPATHETIC',
    default_language VARCHAR(16) NOT NULL DEFAULT 'en',
    active_version_number INT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ai_config_versions (
    id UUID PRIMARY KEY,
    ai_agent_id UUID NOT NULL REFERENCES ai_agents(id),
    version_number INT NOT NULL,
    model_provider VARCHAR(64) NOT NULL,
    model_name VARCHAR(120) NOT NULL,
    confidence_threshold DECIMAL(4,2) NOT NULL DEFAULT 0.80,
    max_clarification_turns INT NOT NULL DEFAULT 2,
    system_instructions TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ai_config_versions_agent_id ON ai_config_versions(ai_agent_id);

CREATE TABLE IF NOT EXISTS knowledge_documents (
    id UUID PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    visibility_scope VARCHAR(32) NOT NULL DEFAULT 'PUBLIC_CUSTOMER',
    status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED',
    active_version INT NOT NULL DEFAULT 1,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS knowledge_chunks (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES knowledge_documents(id),
    chunk_index INT NOT NULL,
    visibility_scope VARCHAR(32) NOT NULL DEFAULT 'PUBLIC_CUSTOMER',
    content TEXT NOT NULL,
    token_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_doc_id ON knowledge_chunks(document_id);
CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_scope ON knowledge_chunks(visibility_scope);

CREATE TABLE IF NOT EXISTS organization_tools (
    id UUID PRIMARY KEY,
    tool_name VARCHAR(100) NOT NULL UNIQUE,
    category VARCHAR(50) NOT NULL,
    risk_level VARCHAR(32) NOT NULL,
    requires_confirmation BOOLEAN NOT NULL DEFAULT FALSE,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tool_executions (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL,
    tool_name VARCHAR(100) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(40) NOT NULL,
    sanitized_input TEXT,
    verified_output TEXT,
    latency_ms INT,
    trace_id VARCHAR(64),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_tool_executions_conv_id ON tool_executions(conversation_id);
CREATE INDEX IF NOT EXISTS idx_tool_executions_status ON tool_executions(status);
