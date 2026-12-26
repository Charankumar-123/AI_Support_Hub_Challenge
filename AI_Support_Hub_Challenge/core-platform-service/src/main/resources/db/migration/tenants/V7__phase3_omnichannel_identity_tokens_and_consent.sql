-- Phase 3: Cross-Channel Customer Identity, Expiring Public Tracking Tokens, and Communication Preferences
-- Strictly additive & idempotent per-tenant migration (tenant_<org>).

ALTER TABLE tickets
    ADD COLUMN IF NOT EXISTS external_thread_id VARCHAR(180);

CREATE INDEX IF NOT EXISTS idx_tickets_external_thread ON tickets(external_thread_id);
CREATE INDEX IF NOT EXISTS idx_customer_identities_customer ON customer_identities(customer_id);
CREATE INDEX IF NOT EXISTS idx_customer_identities_handle ON customer_identities(LOWER(external_handle));

CREATE TABLE IF NOT EXISTS customer_communication_preferences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id UUID NOT NULL UNIQUE REFERENCES customers(id) ON DELETE CASCADE,
    email_opt_in BOOLEAN NOT NULL DEFAULT TRUE,
    whatsapp_opt_in BOOLEAN NOT NULL DEFAULT TRUE,
    sms_opt_in BOOLEAN NOT NULL DEFAULT TRUE,
    voice_callback_opt_in BOOLEAN NOT NULL DEFAULT TRUE,
    preferred_channel VARCHAR(32) NOT NULL DEFAULT 'WEB_TEXT_CHAT',
    preferred_language VARCHAR(16) NOT NULL DEFAULT 'en',
    quiet_hours_start VARCHAR(5),
    quiet_hours_end VARCHAR(5),
    consent_source VARCHAR(64) NOT NULL DEFAULT 'CHANNEL_INTERACTION',
    consent_recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ticket_access_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    token_purpose VARCHAR(32) NOT NULL DEFAULT 'PUBLIC_TRACKING',
    expires_at TIMESTAMPTZ NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    last_accessed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ticket_access_tokens_ticket ON ticket_access_tokens(ticket_id, expires_at DESC);

INSERT INTO customer_communication_preferences (customer_id, preferred_channel)
SELECT c.id,
       CASE
           WHEN c.primary_email IS NOT NULL AND c.primary_phone IS NULL THEN 'EMAIL'
           WHEN c.primary_phone IS NOT NULL THEN 'WHATSAPP'
           ELSE 'WEB_TEXT_CHAT'
       END
FROM customers c
ON CONFLICT (customer_id) DO NOTHING;
