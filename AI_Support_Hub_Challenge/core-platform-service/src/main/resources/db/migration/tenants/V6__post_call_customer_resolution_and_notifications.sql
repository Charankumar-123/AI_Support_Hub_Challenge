-- Post-Call Two-Way Customer Resolution Center (Flipkart-grade Ticket Tracking, Notifications, Callbacks & CSAT)
-- Strictly additive & idempotent per-tenant migration (tenant_<org>).

ALTER TABLE tickets
    ADD COLUMN IF NOT EXISTS customer_unread_updates INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS agent_unread_customer_reply BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS last_customer_reply_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_agent_reply_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS sla_due_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS csat_rating INT,
    ADD COLUMN IF NOT EXISTS csat_feedback TEXT,
    ADD COLUMN IF NOT EXISTS customer_confirmed_closed_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_tickets_agent_unread ON tickets(agent_unread_customer_reply, updated_at DESC);

CREATE TABLE IF NOT EXISTS ticket_outbound_notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    channel_type VARCHAR(32) NOT NULL,
    recipient_handle VARCHAR(180) NOT NULL,
    subject VARCHAR(255),
    message_preview TEXT NOT NULL,
    tracking_url VARCHAR(500) NOT NULL,
    delivery_status VARCHAR(32) NOT NULL DEFAULT 'DISPATCHED',
    provider_reference VARCHAR(160),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ticket_notif_ticket ON ticket_outbound_notifications(ticket_id, created_at DESC);

CREATE TABLE IF NOT EXISTS ticket_callback_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    callback_phone VARCHAR(48) NOT NULL,
    preferred_window VARCHAR(80) NOT NULL DEFAULT 'ASAP',
    notes VARCHAR(500),
    status VARCHAR(32) NOT NULL DEFAULT 'REQUESTED',
    assigned_agent_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ticket_callback_ticket ON ticket_callback_requests(ticket_id, created_at DESC);
