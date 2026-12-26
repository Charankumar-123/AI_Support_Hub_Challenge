-- Phase 2: Human Agent Assignment Engine & Live Conversation Takeover
-- Strictly additive & idempotent per-tenant migration (tenant_<org>).

ALTER TABLE conversations
    ADD COLUMN IF NOT EXISTS ownership_state VARCHAR(32) NOT NULL DEFAULT 'AI_ACTIVE',
    ADD COLUMN IF NOT EXISTS queued_for_human_at TIMESTAMPTZ;

ALTER TABLE tickets
    ADD COLUMN IF NOT EXISTS queued_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS first_assigned_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS assignment_method VARCHAR(32);

CREATE TABLE IF NOT EXISTS agent_profile (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    display_name VARCHAR(150),
    max_concurrent_tickets INT NOT NULL DEFAULT 5,
    max_concurrent_conversations INT NOT NULL DEFAULT 3,
    shift_start_time VARCHAR(5) NOT NULL DEFAULT '00:00',
    shift_end_time VARCHAR(5) NOT NULL DEFAULT '23:59',
    timezone_id VARCHAR(64) NOT NULL DEFAULT 'UTC',
    working_days VARCHAR(32) NOT NULL DEFAULT 'MON,TUE,WED,THU,FRI,SAT,SUN',
    routing_weight INT NOT NULL DEFAULT 100,
    auto_accept_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS agent_availability (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(24) NOT NULL DEFAULT 'AVAILABLE',
    status_reason VARCHAR(255),
    last_status_change_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_agent_availability_status ON agent_availability(status);

CREATE TABLE IF NOT EXISTS agent_skill (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    skill_code VARCHAR(80) NOT NULL,
    proficiency_level INT NOT NULL DEFAULT 3,
    primary_skill BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, skill_code)
);

CREATE INDEX IF NOT EXISTS idx_agent_skill_code ON agent_skill(skill_code);

CREATE TABLE IF NOT EXISTS agent_workload (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    active_ticket_count INT NOT NULL DEFAULT 0,
    active_conversation_count INT NOT NULL DEFAULT 0,
    last_assigned_at TIMESTAMPTZ,
    round_robin_seq BIGINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS agent_presence (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    online BOOLEAN NOT NULL DEFAULT TRUE,
    active_session_id VARCHAR(120),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ticket_assignment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    assigned_agent_id UUID REFERENCES users(id) ON DELETE SET NULL,
    assigned_team_id UUID REFERENCES support_teams(id) ON DELETE SET NULL,
    assigned_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    assignment_method VARCHAR(32) NOT NULL,
    routing_score NUMERIC(8,2),
    routing_reason VARCHAR(500),
    queue_wait_seconds BIGINT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    unassigned_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_ticket_assignment_ticket ON ticket_assignment(ticket_id, assigned_at DESC);
CREATE INDEX IF NOT EXISTS idx_ticket_assignment_agent ON ticket_assignment(assigned_agent_id, active);

CREATE TABLE IF NOT EXISTS conversation_ownership (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID NOT NULL UNIQUE REFERENCES conversations(id) ON DELETE CASCADE,
    ownership_state VARCHAR(32) NOT NULL DEFAULT 'AI_ACTIVE',
    active_agent_id UUID REFERENCES users(id) ON DELETE SET NULL,
    previous_agent_id UUID REFERENCES users(id) ON DELETE SET NULL,
    escalation_reason VARCHAR(255),
    ai_summary TEXT,
    queued_at TIMESTAMPTZ,
    taken_over_at TIMESTAMPTZ,
    released_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    queue_wait_seconds BIGINT NOT NULL DEFAULT 0,
    state_sequence BIGINT NOT NULL DEFAULT 1,
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_conv_ownership_state ON conversation_ownership(ownership_state, queued_at);
CREATE INDEX IF NOT EXISTS idx_conv_ownership_agent ON conversation_ownership(active_agent_id);

CREATE TABLE IF NOT EXISTS agent_transfer_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID REFERENCES conversations(id) ON DELETE CASCADE,
    ticket_id UUID REFERENCES tickets(id) ON DELETE SET NULL,
    from_owner_type VARCHAR(24) NOT NULL,
    from_agent_id UUID REFERENCES users(id) ON DELETE SET NULL,
    to_owner_type VARCHAR(24) NOT NULL,
    to_agent_id UUID REFERENCES users(id) ON DELETE SET NULL,
    transfer_type VARCHAR(32) NOT NULL,
    reason VARCHAR(500),
    actor_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_agent_transfer_conv ON agent_transfer_history(conversation_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_agent_transfer_ticket ON agent_transfer_history(ticket_id, created_at DESC);

-- Bootstrap default routing profile, availability, workload, presence, and GENERAL skill for existing support staff.
INSERT INTO agent_profile (user_id, display_name, max_concurrent_tickets, max_concurrent_conversations)
SELECT u.id, u.full_name, 5, 3
FROM users u
WHERE u.role_code IN ('SUPPORT_AGENT', 'SUPERVISOR', 'SUPPORT_MANAGER', 'ORG_ADMIN')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO agent_availability (user_id, status)
SELECT u.id, 'AVAILABLE'
FROM users u
WHERE u.role_code IN ('SUPPORT_AGENT', 'SUPERVISOR', 'SUPPORT_MANAGER', 'ORG_ADMIN')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO agent_workload (user_id, active_ticket_count, active_conversation_count)
SELECT u.id,
       COALESCE((SELECT COUNT(*) FROM tickets t WHERE t.assigned_agent_id = u.id AND t.status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CUSTOMER', 'WAITING_FOR_CUSTOMER')), 0),
       COALESCE((SELECT COUNT(*) FROM conversations c WHERE c.assigned_agent_id = u.id AND c.status IN ('ACTIVE', 'ESCALATED', 'OPEN')), 0)
FROM users u
WHERE u.role_code IN ('SUPPORT_AGENT', 'SUPERVISOR', 'SUPPORT_MANAGER', 'ORG_ADMIN')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO agent_presence (user_id, online, last_heartbeat_at)
SELECT u.id, TRUE, NOW()
FROM users u
WHERE u.role_code IN ('SUPPORT_AGENT', 'SUPERVISOR', 'SUPPORT_MANAGER', 'ORG_ADMIN')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO agent_skill (user_id, skill_code, proficiency_level, primary_skill)
SELECT u.id, 'GENERAL', 3, TRUE
FROM users u
WHERE u.role_code IN ('SUPPORT_AGENT', 'SUPERVISOR', 'SUPPORT_MANAGER', 'ORG_ADMIN')
ON CONFLICT (user_id, skill_code) DO NOTHING;

-- Backfill conversation_ownership for existing conversations
INSERT INTO conversation_ownership (conversation_id, ownership_state, active_agent_id, queued_at, completed_at)
SELECT c.id,
       CASE
           WHEN UPPER(COALESCE(c.status, '')) IN ('CLOSED', 'RESOLVED', 'COMPLETED') THEN 'COMPLETED'
           WHEN c.assigned_agent_id IS NOT NULL AND COALESCE(c.ai_handled, TRUE) = FALSE THEN 'HUMAN_ACTIVE'
           WHEN UPPER(COALESCE(c.status, '')) = 'ESCALATED' THEN 'HUMAN_REQUESTED'
           ELSE 'AI_ACTIVE'
       END,
       c.assigned_agent_id,
       CASE WHEN UPPER(COALESCE(c.status, '')) = 'ESCALATED' THEN c.created_at ELSE NULL END,
       c.ended_at
FROM conversations c
ON CONFLICT (conversation_id) DO NOTHING;

UPDATE conversations c
SET ownership_state = co.ownership_state
FROM conversation_ownership co
WHERE co.conversation_id = c.id
  AND c.ownership_state <> co.ownership_state;
