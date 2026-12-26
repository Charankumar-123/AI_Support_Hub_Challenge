-- ============================================================================
-- V10: Production Omnichannel Webhook Deduplication & Delivery Status Ledger
--      - Prevents duplicate WhatsApp/Email webhook event processing
--      - Tracks outbound sent/delivered/read/failed statuses (WhatsApp & Email)
--      - Tracks WhatsApp 24-hour customer service window timestamps
-- ============================================================================

CREATE TABLE IF NOT EXISTS omnichannel_webhook_events (
    id UUID PRIMARY KEY,
    channel_type VARCHAR(32) NOT NULL,
    external_event_id VARCHAR(180) NOT NULL,
    payload_summary VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_omni_webhook_event UNIQUE (channel_type, external_event_id)
);

CREATE TABLE IF NOT EXISTS channel_message_deliveries (
    id UUID PRIMARY KEY,
    conversation_id UUID REFERENCES conversations(id) ON DELETE SET NULL,
    ticket_id UUID REFERENCES tickets(id) ON DELETE SET NULL,
    customer_id UUID REFERENCES customers(id) ON DELETE SET NULL,
    channel_type VARCHAR(32) NOT NULL,
    provider_name VARCHAR(64) NOT NULL,
    provider_message_id VARCHAR(180),
    recipient_handle VARCHAR(255) NOT NULL,
    template_name VARCHAR(120),
    delivery_status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    error_message VARCHAR(500),
    last_customer_inbound_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_cmd_provider_msg
    ON channel_message_deliveries(provider_message_id);

CREATE INDEX IF NOT EXISTS idx_cmd_conv_updated
    ON channel_message_deliveries(conversation_id, updated_at DESC);
