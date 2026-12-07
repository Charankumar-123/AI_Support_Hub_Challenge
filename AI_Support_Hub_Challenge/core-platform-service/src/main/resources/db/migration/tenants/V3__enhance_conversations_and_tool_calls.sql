-- ============================================================================
-- V3: Universal Conversation Recording, AI Summarization & Tool-Call Ledger
--   - Records ALL Voice & Text Q&A, rolling/final AI summaries, intent, sentiment,
--     resolution_type (OPEN, RESOLVED_BY_AI, ACTION_COMPLETED, ESCALATED_TO_HUMAN),
--     duration_seconds, and credits_billed (NUMERIC 12,2 exact pro-rata).
--   - Tickets are created STRICTLY when an Action (client workflow/tool call or
--     human involvement / Supervisor approval) is raised.
-- ============================================================================

ALTER TABLE conversations
    ADD COLUMN IF NOT EXISTS detected_intent VARCHAR(80),
    ADD COLUMN IF NOT EXISTS sentiment VARCHAR(24) NOT NULL DEFAULT 'NEUTRAL',
    ADD COLUMN IF NOT EXISTS resolution_type VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    ADD COLUMN IF NOT EXISTS duration_seconds INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS credits_billed NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS ended_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX IF NOT EXISTS idx_conversations_resolution_updated
    ON conversations(resolution_type, updated_at DESC);

CREATE TABLE IF NOT EXISTS conversation_tool_calls (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    ticket_id UUID REFERENCES tickets(id) ON DELETE SET NULL,
    tool_name VARCHAR(100) NOT NULL,
    risk_level VARCHAR(24) NOT NULL DEFAULT 'LOW',
    status VARCHAR(32) NOT NULL,
    sanitized_input TEXT,
    verified_output TEXT,
    latency_ms INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_conv_tool_calls_conv_id
    ON conversation_tool_calls(conversation_id, created_at ASC);
