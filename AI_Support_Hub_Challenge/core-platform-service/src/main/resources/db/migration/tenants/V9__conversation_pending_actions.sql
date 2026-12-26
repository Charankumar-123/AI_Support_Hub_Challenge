-- ============================================================================
-- V9: Persisted Customer Action Confirmation State Machine (Phase 3)
-- ============================================================================

CREATE TABLE IF NOT EXISTS conversation_pending_actions (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL,
    external_customer_id VARCHAR(64) NOT NULL,
    tool_name VARCHAR(100) NOT NULL,
    action_type VARCHAR(64) NOT NULL,
    order_id BIGINT,
    order_number VARCHAR(64),
    payload_json TEXT,
    confirmation_prompt TEXT,
    idempotency_key VARCHAR(128) NOT NULL,
    risk_level VARCHAR(24) NOT NULL DEFAULT 'MEDIUM',
    status VARCHAR(40) NOT NULL DEFAULT 'PENDING_CUSTOMER_CONFIRMATION',
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_pending_actions_conv_status
    ON conversation_pending_actions(conversation_id, status, updated_at DESC);
