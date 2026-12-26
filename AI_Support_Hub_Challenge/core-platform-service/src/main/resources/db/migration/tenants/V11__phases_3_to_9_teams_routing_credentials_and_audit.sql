-- ============================================================================
-- V11: Phases 3-9 Tenant Teams, Members, Credentials Encryption, Lockout & Retention
-- Strictly additive & idempotent per-tenant migration (tenant_<key>).
-- ============================================================================

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS employee_code VARCHAR(40),
    ADD COLUMN IF NOT EXISTS primary_team_id UUID,
    ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS locked_until TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS deactivated_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE support_teams
    ADD COLUMN IF NOT EXISTS supervisor_id UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS description VARCHAR(255),
    ADD COLUMN IF NOT EXISTS category_codes VARCHAR(300);

CREATE TABLE IF NOT EXISTS team_members (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    team_id UUID NOT NULL REFERENCES support_teams(id) ON DELETE CASCADE,
    agent_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    is_lead BOOLEAN NOT NULL DEFAULT FALSE,
    joined_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (team_id, agent_id)
);

CREATE INDEX IF NOT EXISTS idx_team_members_team ON team_members(team_id);
CREATE INDEX IF NOT EXISTS idx_team_members_agent ON team_members(agent_id);

ALTER TABLE agent_profile
    ADD COLUMN IF NOT EXISTS supported_languages VARCHAR(120) NOT NULL DEFAULT 'en';

ALTER TABLE channel_configs
    ADD COLUMN IF NOT EXISTS encrypted_credentials TEXT,
    ADD COLUMN IF NOT EXISTS credentials_hint VARCHAR(64),
    ADD COLUMN IF NOT EXISTS allowed_domains VARCHAR(500),
    ADD COLUMN IF NOT EXISTS last_tested_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS last_test_status VARCHAR(32),
    ADD COLUMN IF NOT EXISTS last_test_message VARCHAR(300);

CREATE TABLE IF NOT EXISTS tenant_retention_policies (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_retention_days INT NOT NULL DEFAULT 365,
    audit_log_retention_days INT NOT NULL DEFAULT 730,
    attachment_retention_days INT NOT NULL DEFAULT 180,
    pii_masking_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by_user_id UUID,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO tenant_retention_policies (id, ticket_retention_days, audit_log_retention_days, attachment_retention_days, pii_masking_enabled)
SELECT gen_random_uuid(), 365, 730, 180, TRUE
WHERE NOT EXISTS (SELECT 1 FROM tenant_retention_policies);
