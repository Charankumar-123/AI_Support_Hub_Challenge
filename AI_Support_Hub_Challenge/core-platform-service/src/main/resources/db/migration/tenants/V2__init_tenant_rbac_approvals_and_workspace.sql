-- ============================================================================
-- Tenant Data Plane V2 Migration:
-- 1. Granular Tenant RBAC Functionalities & Per-User GRANT/REVOKE Overrides
-- 2. User-to-Department/Team Assignments
-- 3. Ticket Comments, Conversation Messages, High-Risk Approval Requests
-- 4. Business Hours Calendars, Omnichannel Channel Configs & Customer Identities
-- ============================================================================

-- Ensure all 7 Organization Staff Roles exist (idempotent for fresh & existing tenants)
INSERT INTO roles (id, role_code, display_name, description) VALUES
    ('10000000-0000-0000-0000-000000000001', 'ORG_ADMIN', 'Organization Admin', 'Full governance of tenant users, channels, billing & settings'),
    ('10000000-0000-0000-0000-000000000002', 'AI_CONFIG_ADMIN', 'AI Configuration Admin', 'Manage AI personas, guardrails, model routing & tool enablement'),
    ('10000000-0000-0000-0000-000000000003', 'INTEGRATION_ADMIN', 'Integration Admin', 'Configure Embedded SDK keys, REST mappings & Outbound Connectors'),
    ('10000000-0000-0000-0000-000000000004', 'KNOWLEDGE_MANAGER', 'Knowledge Manager', 'Upload, version, review & publish RAG knowledge documents'),
    ('10000000-0000-0000-0000-000000000005', 'SUPPORT_MANAGER', 'Support Manager', 'Configure support teams, queues, SLAs & business hours'),
    ('10000000-0000-0000-0000-000000000006', 'SUPERVISOR', 'Supervisor', 'Monitor live queues, voice escalations & approve HIGH-risk AI actions'),
    ('10000000-0000-0000-0000-000000000007', 'SUPPORT_AGENT', 'Support Agent', 'Handle assigned tickets, live chat/voice takeovers & customer issues')
ON CONFLICT (role_code) DO NOTHING;

-- 1. Granular Tenant Functionalities Catalog
CREATE TABLE IF NOT EXISTS tenant_functionalities (
    code VARCHAR(64) PRIMARY KEY,
    module_name VARCHAR(64) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    description VARCHAR(300) NOT NULL,
    sort_order INT NOT NULL DEFAULT 10
);

CREATE TABLE IF NOT EXISTS role_functionalities (
    role_code VARCHAR(48) NOT NULL REFERENCES roles(role_code) ON DELETE CASCADE,
    functionality_code VARCHAR(64) NOT NULL REFERENCES tenant_functionalities(code) ON DELETE CASCADE,
    PRIMARY KEY (role_code, functionality_code)
);

CREATE TABLE IF NOT EXISTS user_functionality_overrides (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    functionality_code VARCHAR(64) NOT NULL REFERENCES tenant_functionalities(code) ON DELETE CASCADE,
    override_type VARCHAR(16) NOT NULL CHECK (override_type IN ('GRANT', 'REVOKE')),
    granted_by_user_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_tenant_user_func_override UNIQUE (user_id, functionality_code)
);

CREATE INDEX IF NOT EXISTS idx_tenant_user_overrides_user ON user_functionality_overrides(user_id);

-- 2. Staff Department / Team Assignment
CREATE TABLE IF NOT EXISTS user_department_assignments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    department_id UUID NOT NULL REFERENCES departments(id) ON DELETE CASCADE,
    support_team_id UUID REFERENCES support_teams(id) ON DELETE SET NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_user_dept_assignment UNIQUE (user_id, department_id)
);

CREATE INDEX IF NOT EXISTS idx_user_dept_assign_user ON user_department_assignments(user_id);

-- 3. Ticket Comments (Public Replies vs Private Internal Agent Notes)
CREATE TABLE IF NOT EXISTS ticket_comments (
    id UUID PRIMARY KEY,
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    author_id VARCHAR(64) NOT NULL,
    author_role VARCHAR(48) NOT NULL,
    author_name VARCHAR(120) NOT NULL,
    body TEXT NOT NULL,
    is_internal BOOLEAN NOT NULL DEFAULT FALSE,
    channel_type VARCHAR(32) DEFAULT 'WEB_TEXT_CHAT',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ticket_comments_ticket_id ON ticket_comments(ticket_id, created_at ASC);

-- 4. Conversation Messages (Omnichannel Transcript)
CREATE TABLE IF NOT EXISTS conversation_messages (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    sender_type VARCHAR(32) NOT NULL, -- CUSTOMER, AI, AGENT, SYSTEM
    sender_id VARCHAR(64),
    sender_name VARCHAR(120),
    channel_type VARCHAR(32) NOT NULL DEFAULT 'WEB_TEXT_CHAT',
    content TEXT NOT NULL,
    metadata_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_conv_messages_conv_id ON conversation_messages(conversation_id, created_at ASC);

-- 5. High-Risk AI Action Approval Requests (Supervisor Queue)
CREATE TABLE IF NOT EXISTS approval_requests (
    id UUID PRIMARY KEY,
    ticket_id UUID REFERENCES tickets(id) ON DELETE SET NULL,
    conversation_id UUID REFERENCES conversations(id) ON DELETE SET NULL,
    customer_id UUID REFERENCES customers(id) ON DELETE SET NULL,
    tool_name VARCHAR(100) NOT NULL,
    risk_level VARCHAR(24) NOT NULL DEFAULT 'HIGH',
    action_summary VARCHAR(300) NOT NULL,
    sanitized_payload TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING', -- PENDING, APPROVED, REJECTED, EXPIRED
    decided_by_user_id UUID,
    decided_by_name VARCHAR(120),
    decision_reason TEXT,
    expires_at TIMESTAMP WITH TIME ZONE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_approval_requests_status ON approval_requests(status, created_at DESC);

-- 6. Business Hours Calendars
CREATE TABLE IF NOT EXISTS business_hours_calendars (
    id UUID PRIMARY KEY,
    department_id UUID REFERENCES departments(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
    working_days VARCHAR(64) NOT NULL DEFAULT 'MON,TUE,WED,THU,FRI',
    open_time VARCHAR(16) NOT NULL DEFAULT '09:00',
    close_time VARCHAR(16) NOT NULL DEFAULT '18:00',
    is_24x7 BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 7. Omnichannel Customer Entry Configurations (Web Text, Web Voice, Telephone, WhatsApp, Email)
CREATE TABLE IF NOT EXISTS channel_configs (
    channel_type VARCHAR(32) PRIMARY KEY, -- WEB_TEXT_CHAT, WEB_VOICE_CHAT, TELEPHONE_CALL, WHATSAPP, EMAIL
    display_name VARCHAR(100) NOT NULL,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    provider_name VARCHAR(64) NOT NULL,
    endpoint_address VARCHAR(180),
    webhook_secret_ref VARCHAR(180),
    welcome_message VARCHAR(400) NOT NULL,
    config_json TEXT,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 8. Omnichannel Customer Identities (Unifies Phone, WhatsApp, Email, Web Session)
CREATE TABLE IF NOT EXISTS customer_identities (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    channel_type VARCHAR(32) NOT NULL,
    external_handle VARCHAR(180) NOT NULL,
    verification_level VARCHAR(32) NOT NULL DEFAULT 'UNVERIFIED', -- UNVERIFIED, SESSION_VERIFIED, OTP_VERIFIED, EMAIL_VERIFIED
    otp_hash VARCHAR(128),
    otp_expires_at TIMESTAMP WITH TIME ZONE,
    verified_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_customer_channel_handle UNIQUE (channel_type, external_handle)
);

CREATE INDEX IF NOT EXISTS idx_customer_identities_customer ON customer_identities(customer_id);

-- Seed 18 Tenant Staff Functionalities
INSERT INTO tenant_functionalities (code, module_name, display_name, description, sort_order) VALUES
    ('ORG_OVERVIEW_VIEW', 'Workspace', 'View Workspace Overview', 'Access organization KPIs, health, and quickstart workspace summary', 10),
    ('ORG_SETTINGS_MANAGE', 'Workspace', 'Manage Organization & Channels', 'Update organization profile, timezone, and omnichannel customer entry configs', 20),
    ('BILLING_WALLET_VIEW', 'Billing', 'View Credit Wallet & Ledger', 'Inspect subscription tier, available credits, and double-entry credit ledger', 30),
    ('TENANT_USER_VIEW', 'Tenant IAM', 'View Staff Users & Roles', 'List organization staff accounts, assigned roles, and effective permissions', 40),
    ('TENANT_USER_MANAGE', 'Tenant IAM', 'Manage Staff Users & Access', 'Create staff users, assign roles, departments, and grant/revoke functionalities', 50),
    ('DEPT_TEAM_MANAGE', 'Support Ops', 'Manage Departments & Teams', 'Create and update departments, support teams, and ticket routing strategies', 60),
    ('SLA_POLICY_MANAGE', 'Support Ops', 'Manage SLA & Business Hours', 'Configure first-response/resolution SLA targets and business hours calendars', 70),
    ('TICKET_QUEUE_VIEW', 'Agent Inbox', 'View Ticket & Chat Queues', 'Inspect assigned tickets, unassigned team queues, and omnichannel transcripts', 80),
    ('TICKET_WORK_ASSIGNED', 'Agent Inbox', 'Work & Resolve Tickets', 'Claim unassigned tickets, transition statuses, and send public/internal replies', 90),
    ('TEAM_QUEUE_MONITOR', 'Supervisor', 'Monitor Team Queues & Reassign', 'View cross-team SLA alerts and reassign tickets across support agents', 100),
    ('APPROVAL_QUEUE_MANAGE', 'Supervisor', 'Approve High-Risk AI Actions', 'Approve or reject pending HIGH-risk AI action requests with audit reason', 110),
    ('AI_CONFIG_VIEW', 'AI Studio', 'View AI Agent Config', 'Inspect AI persona, prompts, model settings, and version history', 120),
    ('AI_CONFIG_MANAGE', 'AI Studio', 'Manage AI Agent & Rollback', 'Update AI persona, publish new config versions, and perform 1-click rollback', 130),
    ('TOOL_POLICY_MANAGE', 'AI Studio', 'Manage Tool Risk & Policies', 'Enable/disable organization tools, adjust risk tiers, and inspect executions', 140),
    ('KB_DOCUMENT_VIEW', 'Knowledge Base', 'View Knowledge Base Docs', 'Browse published and internal RAG knowledge documents and chunks', 150),
    ('KB_DOCUMENT_MANAGE', 'Knowledge Base', 'Manage Knowledge Base Docs', 'Upload, version, chunk, publish, and archive RAG knowledge documents', 160),
    ('INTEGRATION_VIEW', 'Integrations', 'View Integrations & SDK', 'Inspect configured Embedded SDKs, REST mappings, connectors, and webhooks', 170),
    ('INTEGRATION_MANAGE', 'Integrations', 'Manage Integrations & SDK Keys', 'Create integrations, rotate SDK keys, manage tool mappings and connectors', 180),
    ('AUDIT_LOG_VIEW', 'Compliance', 'View Tenant Audit Logs', 'Inspect immutable security, access, approval, and operational audit logs', 190)
ON CONFLICT (code) DO NOTHING;

-- Seed Role -> Default Functionalities Matrix
-- ORG_ADMIN: All 19 functionalities
INSERT INTO role_functionalities (role_code, functionality_code)
SELECT 'ORG_ADMIN', code FROM tenant_functionalities
ON CONFLICT DO NOTHING;

-- AI_CONFIG_ADMIN
INSERT INTO role_functionalities (role_code, functionality_code) VALUES
    ('AI_CONFIG_ADMIN', 'ORG_OVERVIEW_VIEW'),
    ('AI_CONFIG_ADMIN', 'AI_CONFIG_VIEW'),
    ('AI_CONFIG_ADMIN', 'AI_CONFIG_MANAGE'),
    ('AI_CONFIG_ADMIN', 'TOOL_POLICY_MANAGE'),
    ('AI_CONFIG_ADMIN', 'KB_DOCUMENT_VIEW'),
    ('AI_CONFIG_ADMIN', 'INTEGRATION_VIEW')
ON CONFLICT DO NOTHING;

-- INTEGRATION_ADMIN
INSERT INTO role_functionalities (role_code, functionality_code) VALUES
    ('INTEGRATION_ADMIN', 'ORG_OVERVIEW_VIEW'),
    ('INTEGRATION_ADMIN', 'INTEGRATION_VIEW'),
    ('INTEGRATION_ADMIN', 'INTEGRATION_MANAGE'),
    ('INTEGRATION_ADMIN', 'TOOL_POLICY_MANAGE')
ON CONFLICT DO NOTHING;

-- KNOWLEDGE_MANAGER
INSERT INTO role_functionalities (role_code, functionality_code) VALUES
    ('KNOWLEDGE_MANAGER', 'ORG_OVERVIEW_VIEW'),
    ('KNOWLEDGE_MANAGER', 'KB_DOCUMENT_VIEW'),
    ('KNOWLEDGE_MANAGER', 'KB_DOCUMENT_MANAGE'),
    ('KNOWLEDGE_MANAGER', 'AI_CONFIG_VIEW')
ON CONFLICT DO NOTHING;

-- SUPPORT_MANAGER
INSERT INTO role_functionalities (role_code, functionality_code) VALUES
    ('SUPPORT_MANAGER', 'ORG_OVERVIEW_VIEW'),
    ('SUPPORT_MANAGER', 'TENANT_USER_VIEW'),
    ('SUPPORT_MANAGER', 'DEPT_TEAM_MANAGE'),
    ('SUPPORT_MANAGER', 'SLA_POLICY_MANAGE'),
    ('SUPPORT_MANAGER', 'TICKET_QUEUE_VIEW'),
    ('SUPPORT_MANAGER', 'TICKET_WORK_ASSIGNED'),
    ('SUPPORT_MANAGER', 'TEAM_QUEUE_MONITOR'),
    ('SUPPORT_MANAGER', 'KB_DOCUMENT_VIEW')
ON CONFLICT DO NOTHING;

-- SUPERVISOR
INSERT INTO role_functionalities (role_code, functionality_code) VALUES
    ('SUPERVISOR', 'ORG_OVERVIEW_VIEW'),
    ('SUPERVISOR', 'TICKET_QUEUE_VIEW'),
    ('SUPERVISOR', 'TICKET_WORK_ASSIGNED'),
    ('SUPERVISOR', 'TEAM_QUEUE_MONITOR'),
    ('SUPERVISOR', 'APPROVAL_QUEUE_MANAGE'),
    ('SUPERVISOR', 'KB_DOCUMENT_VIEW'),
    ('SUPERVISOR', 'AUDIT_LOG_VIEW')
ON CONFLICT DO NOTHING;

-- SUPPORT_AGENT
INSERT INTO role_functionalities (role_code, functionality_code) VALUES
    ('SUPPORT_AGENT', 'ORG_OVERVIEW_VIEW'),
    ('SUPPORT_AGENT', 'TICKET_QUEUE_VIEW'),
    ('SUPPORT_AGENT', 'TICKET_WORK_ASSIGNED'),
    ('SUPPORT_AGENT', 'KB_DOCUMENT_VIEW')
ON CONFLICT DO NOTHING;

-- Seed Default Omnichannel Customer Entry Configurations
INSERT INTO channel_configs (channel_type, display_name, is_enabled, provider_name, endpoint_address, welcome_message) VALUES
    ('WEB_TEXT_CHAT', 'Webpage Text Chat Widget', TRUE, 'EDESK_NATIVE_WIDGET', '/support/{tenantKey}', 'Hi! Welcome to customer support. How can I help you today?'),
    ('WEB_VOICE_CHAT', 'Webpage Voice Chat (WebRTC)', TRUE, 'EDESK_WEBRTC_VOICE', '/support/{tenantKey}?mode=voice', 'Hello! Tap the microphone and speak your request.'),
    ('TELEPHONE_CALL', 'Telephone Call (PSTN / SIP)', TRUE, 'TWILIO_EXOTEL_SIP', '+91-80-4000-0000', 'Welcome to automated phone support. Please state how we can help you.'),
    ('WHATSAPP', 'WhatsApp Business', TRUE, 'META_CLOUD_API', '+91-98000-00000', 'Hello! Reply here anytime for instant order, booking, or support help.'),
    ('EMAIL', 'Support Email Ingestion', TRUE, 'INBOUND_SMTP_WEBHOOK', 'support@yourcompany.com', 'Thank you for emailing support. We have logged your request.')
ON CONFLICT (channel_type) DO NOTHING;

-- Seed Default Business Hours Calendar
INSERT INTO business_hours_calendars (id, name, timezone, working_days, open_time, close_time, is_24x7)
SELECT '20000000-0000-0000-0000-000000000001', 'Standard Support Hours', 'Asia/Kolkata', 'MON,TUE,WED,THU,FRI', '09:00', '18:00', FALSE
WHERE NOT EXISTS (SELECT 1 FROM business_hours_calendars);
