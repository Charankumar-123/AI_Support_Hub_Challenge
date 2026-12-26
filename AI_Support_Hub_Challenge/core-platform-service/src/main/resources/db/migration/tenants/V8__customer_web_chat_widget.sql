-- ============================================================================
-- Tenant Data Plane V8 Migration: Customer Web Chat Widget Support
--   - Adds widget-friendly title and last_message_preview on conversations
--   - Adds tenant-isolated conversation_attachments table for chat file/image uploads
-- ============================================================================

ALTER TABLE conversations
    ADD COLUMN IF NOT EXISTS title VARCHAR(255),
    ADD COLUMN IF NOT EXISTS last_message_preview VARCHAR(500);

UPDATE conversations
SET title = COALESCE(title, LEFT(summary, 255), 'Support Chat')
WHERE title IS NULL;

CREATE TABLE IF NOT EXISTS conversation_attachments (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    message_id UUID REFERENCES conversation_messages(id) ON DELETE SET NULL,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    file_size BIGINT NOT NULL,
    is_image BOOLEAN NOT NULL DEFAULT FALSE,
    data_base64 TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_conv_attachments_conv
    ON conversation_attachments(conversation_id, created_at ASC);

CREATE INDEX IF NOT EXISTS idx_conv_attachments_msg
    ON conversation_attachments(message_id);
