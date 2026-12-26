-- ============================================================================
-- Tenant Data Plane V4 Migration: Complete Conversation & Ticket Lifecycle
--   - Decouples conversations (interactions) from tickets (issues) via N:M
--   - Adds categories, status transition history, activity log, attachments,
--     duplicate/related ticket linking, and lifecycle timestamps
-- ============================================================================

-- 1. Ticket Categories Catalog
CREATE TABLE IF NOT EXISTS ticket_categories (
    id UUID PRIMARY KEY,
    code VARCHAR(48) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    default_priority VARCHAR(24) NOT NULL DEFAULT 'MEDIUM',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 10,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO ticket_categories (id, code, name, description, default_priority, is_active, sort_order) VALUES
    ('30000000-0000-0000-0000-000000000001', 'BILLING', 'Billing & Payments', 'Invoices, charges, refunds, plan pricing, and payment failures', 'HIGH', TRUE, 10),
    ('30000000-0000-0000-0000-000000000002', 'TECHNICAL', 'Technical Support', 'Service errors, bugs, connectivity, and integration troubleshooting', 'HIGH', TRUE, 20),
    ('30000000-0000-0000-0000-000000000003', 'BOOKING', 'Booking & Scheduling', 'Appointments, room/table/slot bookings, cancellations, and rescheduling', 'MEDIUM', TRUE, 30),
    ('30000000-0000-0000-0000-000000000004', 'DELIVERY', 'Order & Delivery', 'Order tracking, fulfillment delays, returns, and missing items', 'MEDIUM', TRUE, 40),
    ('30000000-0000-0000-0000-000000000005', 'ACCOUNT', 'Account & Verification', 'Profile updates, OTP/identity verification, and access requests', 'MEDIUM', TRUE, 50),
    ('30000000-0000-0000-0000-000000000006', 'GENERAL', 'General Support', 'General customer inquiries, feedback, and post-call follow-ups', 'MEDIUM', TRUE, 60)
ON CONFLICT (code) DO NOTHING;

-- 2. Extend tickets with category, source channel, parent issue, and lifecycle timestamps
ALTER TABLE tickets
    ADD COLUMN IF NOT EXISTS category_id UUID REFERENCES ticket_categories(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS category_code VARCHAR(48) NOT NULL DEFAULT 'GENERAL',
    ADD COLUMN IF NOT EXISTS source_channel VARCHAR(32) NOT NULL DEFAULT 'WEB_TEXT_CHAT',
    ADD COLUMN IF NOT EXISTS parent_ticket_id UUID REFERENCES tickets(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS assigned_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS first_responded_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS resolved_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS closed_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX IF NOT EXISTS idx_tickets_category_code ON tickets(category_code, status);
CREATE INDEX IF NOT EXISTS idx_tickets_assigned_agent ON tickets(assigned_agent_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_tickets_customer_created ON tickets(customer_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_tickets_parent_ticket ON tickets(parent_ticket_id);

-- 3. N:M Conversation <-> Ticket Link Table (1 conversation can spawn multiple issues; 1 issue can span multiple conversations)
CREATE TABLE IF NOT EXISTS ticket_conversations (
    id UUID PRIMARY KEY,
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    link_reason VARCHAR(120) NOT NULL DEFAULT 'ORIGINATING_INTERACTION',
    created_by VARCHAR(120),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_ticket_conversation UNIQUE (ticket_id, conversation_id)
);

CREATE INDEX IF NOT EXISTS idx_ticket_conv_ticket ON ticket_conversations(ticket_id, created_at ASC);
CREATE INDEX IF NOT EXISTS idx_ticket_conv_conv ON ticket_conversations(conversation_id, created_at ASC);

-- Backfill existing tickets -> conversations links idempotently
INSERT INTO ticket_conversations (id, ticket_id, conversation_id, link_reason, created_by, created_at)
SELECT t.id, t.id, t.conversation_id, 'ORIGINATING_INTERACTION', 'SYSTEM_MIGRATION', t.created_at
FROM tickets t
WHERE t.conversation_id IS NOT NULL
ON CONFLICT (ticket_id, conversation_id) DO NOTHING;

-- 4. Ticket Relationships (Related / Duplicate Linking)
CREATE TABLE IF NOT EXISTS ticket_links (
    id UUID PRIMARY KEY,
    source_ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    target_ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    link_type VARCHAR(32) NOT NULL CHECK (link_type IN ('RELATED', 'DUPLICATE_OF', 'CAUSED_BY', 'FOLLOW_UP_OF')),
    notes VARCHAR(255),
    created_by_id VARCHAR(64),
    created_by_name VARCHAR(120),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_ticket_link UNIQUE (source_ticket_id, target_ticket_id, link_type)
);

CREATE INDEX IF NOT EXISTS idx_ticket_links_source ON ticket_links(source_ticket_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_ticket_links_target ON ticket_links(target_ticket_id, created_at DESC);

-- 5. Ticket Activity Timeline (Every action/event on a ticket)
CREATE TABLE IF NOT EXISTS ticket_activities (
    id UUID PRIMARY KEY,
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    activity_type VARCHAR(48) NOT NULL,
    actor_id VARCHAR(64) NOT NULL,
    actor_name VARCHAR(120) NOT NULL,
    actor_role VARCHAR(48) NOT NULL,
    description TEXT NOT NULL,
    metadata_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ticket_activities_ticket ON ticket_activities(ticket_id, created_at ASC);

-- 6. Ticket Status Transition History
CREATE TABLE IF NOT EXISTS ticket_status_history (
    id UUID PRIMARY KEY,
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    from_status VARCHAR(32),
    to_status VARCHAR(32) NOT NULL,
    changed_by_id VARCHAR(64) NOT NULL,
    changed_by_name VARCHAR(120) NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ticket_status_hist_ticket ON ticket_status_history(ticket_id, created_at ASC);

-- 7. Ticket Attachments (Images, Documents, Audio recordings, Screenshots)
CREATE TABLE IF NOT EXISTS ticket_attachments (
    id UUID PRIMARY KEY,
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    media_kind VARCHAR(32) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    storage_key VARCHAR(255) NOT NULL,
    data_base64 TEXT,
    uploaded_by_id VARCHAR(64) NOT NULL,
    uploaded_by_name VARCHAR(120) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ticket_attachments_ticket ON ticket_attachments(ticket_id, created_at DESC);
