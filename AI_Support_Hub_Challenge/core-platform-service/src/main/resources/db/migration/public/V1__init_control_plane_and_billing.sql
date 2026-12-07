-- ============================================================================
-- Control Plane, Hybrid Subscription & Credit Wallet Schema ('public' in core_platform_db)
-- Zero tenant business records (tickets, conversations, customers) reside in 'public'.
-- ============================================================================

CREATE TABLE IF NOT EXISTS subscription_plans (
    plan_code VARCHAR(32) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    tagline VARCHAR(255) NOT NULL,
    monthly_price_paise BIGINT NOT NULL,
    annual_price_paise BIGINT NOT NULL,
    monthly_price_usd INT NOT NULL,
    included_monthly_credits BIGINT NOT NULL,
    max_agent_seats INT NOT NULL,
    entitlements VARCHAR(500) NOT NULL,
    highlight_badge VARCHAR(64),
    sort_order INT NOT NULL
);

INSERT INTO subscription_plans (
    plan_code, display_name, tagline, monthly_price_paise, annual_price_paise,
    monthly_price_usd, included_monthly_credits, max_agent_seats, entitlements, highlight_badge, sort_order
) VALUES
    ('STARTER', 'Starter Tier', 'Omnichannel Chat, RAG Knowledge Base, Embedded SDK & Ticket Engine for growing teams', 499900, 4999000, 59, 10000, 5, 'OMNICHANNEL_CHAT,RAG_KNOWLEDGE,EMBEDDED_SDK,TICKET_SLA', NULL, 1),
    ('GROWTH', 'Growth Tier', 'Full-Duplex Voice Support, 4-Flow Voice Auth Bridge, Outbound mTLS Connector & Policy Engine', 1499900, 14999000, 179, 40000, 25, 'OMNICHANNEL_CHAT,RAG_KNOWLEDGE,EMBEDDED_SDK,TICKET_SLA,VOICE_STREAMING,OUTBOUND_CONNECTOR,DAG_WORKFLOWS', 'MOST POPULAR', 2),
    ('ENTERPRISE', 'Enterprise Tier', 'Dedicated Schema-Per-Tenant Isolation, Multi-LLM Router, BYOK, Custom SLAs & Audit Streaming', 3999900, 39999000, 479, 125000, 100, 'OMNICHANNEL_CHAT,RAG_KNOWLEDGE,EMBEDDED_SDK,TICKET_SLA,VOICE_STREAMING,OUTBOUND_CONNECTOR,DAG_WORKFLOWS,ENTERPRISE_BYOK,COMPLIANCE_AUDIT', 'REGULATED & ENTERPRISE', 3)
ON CONFLICT (plan_code) DO NOTHING;

CREATE TABLE IF NOT EXISTS credit_topup_packs (
    pack_code VARCHAR(32) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    credits BIGINT NOT NULL,
    price_paise BIGINT NOT NULL,
    price_usd INT NOT NULL,
    bonus_percentage INT NOT NULL DEFAULT 0,
    sort_order INT NOT NULL
);

INSERT INTO credit_topup_packs (pack_code, display_name, credits, price_paise, price_usd, bonus_percentage, sort_order) VALUES
    ('NONE', 'No Extra Top-Up (Use Plan Included Credits)', 0, 0, 0, 0, 1),
    ('PACK_5K', '+5,000 Platform Credits Pack', 5000, 199900, 24, 0, 2),
    ('PACK_25K', '+25,000 Platform Credits Pack (10% Bonus)', 27500, 899900, 108, 10, 3),
    ('PACK_100K', '+100,000 Platform Credits Pack (20% Bonus)', 120000, 3199900, 385, 20, 4)
ON CONFLICT (pack_code) DO NOTHING;

CREATE TABLE IF NOT EXISTS credit_rate_cards (
    usage_category VARCHAR(64) PRIMARY KEY,
    display_name VARCHAR(120) NOT NULL,
    credits_per_unit DECIMAL(10,2) NOT NULL,
    unit_label VARCHAR(64) NOT NULL,
    charge_policy VARCHAR(200) NOT NULL
);

INSERT INTO credit_rate_cards (usage_category, display_name, credits_per_unit, unit_label, charge_policy) VALUES
    ('AI_TURN_PLATFORM_LLM', 'AI Conversational & Hybrid RAG Turn (Platform LLM)', 1.00, 'per turn', 'Charged on completed AI response'),
    ('AI_TURN_BYOK', 'AI Conversational Turn (Bring-Your-Own-Key LLM)', 0.20, 'per turn', 'Discounted orchestration-only rate'),
    ('TOOL_EXECUTION_SUCCEEDED', 'Verified Tool / @SupportAction Execution', 2.00, 'per verified action', 'Charged STRICTLY on verified SUCCEEDED outcome (0 charge on FAILED/TIMED_OUT)'),
    ('VOICE_MINUTE', 'Real-Time Voice Support (SIP/WebRTC + STT + TTS)', 5.00, 'per minute', 'Metered per active connected voice minute'),
    ('OTP_SMS', 'Step-Up Voice/SMS OTP Verification', 1.00, 'per OTP challenge', 'Charged on carrier dispatch'),
    ('RAG_DOCUMENT_BATCH', 'Knowledge Base Document Chunking & Vector Indexing', 1.00, 'per 50 pages', 'Charged on successful HNSW vector commit')
ON CONFLICT (usage_category) DO NOTHING;

CREATE TABLE IF NOT EXISTS onboarding_registrations (
    id UUID PRIMARY KEY,
    organization_name VARCHAR(160) NOT NULL,
    tenant_key VARCHAR(40) NOT NULL,
    tenant_schema VARCHAR(48) NOT NULL,
    industry_type VARCHAR(40) NOT NULL,
    default_timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
    default_language VARCHAR(16) NOT NULL DEFAULT 'en',
    admin_full_name VARCHAR(120) NOT NULL,
    admin_email VARCHAR(160) NOT NULL,
    admin_phone VARCHAR(32) NOT NULL,
    admin_password_hash VARCHAR(255) NOT NULL,
    plan_code VARCHAR(32) NOT NULL,
    billing_cycle VARCHAR(16) NOT NULL DEFAULT 'MONTHLY',
    credit_pack_code VARCHAR(32) NOT NULL DEFAULT 'NONE',
    auto_recharge_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    auto_recharge_threshold BIGINT NOT NULL DEFAULT 2000,
    auto_recharge_amount BIGINT NOT NULL DEFAULT 27500,
    expected_amount_paise BIGINT NOT NULL,
    expected_plan_credits BIGINT NOT NULL,
    expected_topup_credits BIGINT NOT NULL,
    expected_total_credits BIGINT NOT NULL,
    status VARCHAR(40) NOT NULL,
    claim_token_hash VARCHAR(128) NOT NULL,
    session_claimed_at TIMESTAMP WITH TIME ZONE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    organization_id UUID,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_onboarding_reg_tenant_key ON onboarding_registrations(tenant_key);
CREATE INDEX IF NOT EXISTS idx_onboarding_reg_status ON onboarding_registrations(status);

CREATE TABLE IF NOT EXISTS organizations (
    id UUID PRIMARY KEY,
    tenant_key VARCHAR(40) NOT NULL UNIQUE,
    tenant_schema VARCHAR(48) NOT NULL UNIQUE,
    name VARCHAR(160) NOT NULL,
    industry_type VARCHAR(40) NOT NULL,
    isolation_mode VARCHAR(32) NOT NULL DEFAULT 'SCHEMA_PER_TENANT',
    status VARCHAR(40) NOT NULL,
    default_timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
    default_language VARCHAR(16) NOT NULL DEFAULT 'en',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_organizations_status ON organizations(status);

CREATE TABLE IF NOT EXISTS subscriptions (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL UNIQUE REFERENCES organizations(id),
    plan_code VARCHAR(32) NOT NULL,
    billing_cycle VARCHAR(16) NOT NULL,
    included_monthly_credits BIGINT NOT NULL,
    max_agent_seats INT NOT NULL,
    entitlements VARCHAR(500) NOT NULL,
    status VARCHAR(32) NOT NULL,
    current_period_start TIMESTAMP WITH TIME ZONE NOT NULL,
    current_period_end TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS credit_wallets (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL UNIQUE REFERENCES organizations(id),
    available_credits BIGINT NOT NULL DEFAULT 0,
    reserved_credits BIGINT NOT NULL DEFAULT 0,
    lifetime_granted_credits BIGINT NOT NULL DEFAULT 0,
    lifetime_consumed_credits BIGINT NOT NULL DEFAULT 0,
    auto_recharge_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    auto_recharge_threshold BIGINT NOT NULL DEFAULT 2000,
    auto_recharge_amount BIGINT NOT NULL DEFAULT 27500,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS credit_ledger_entries (
    id UUID PRIMARY KEY,
    wallet_id UUID NOT NULL REFERENCES credit_wallets(id),
    organization_id UUID NOT NULL REFERENCES organizations(id),
    entry_type VARCHAR(48) NOT NULL,
    credit_delta BIGINT NOT NULL,
    balance_after BIGINT NOT NULL,
    usage_category VARCHAR(64) NOT NULL,
    description VARCHAR(300) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL UNIQUE,
    trace_id VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_credit_ledger_org_id ON credit_ledger_entries(organization_id, created_at DESC);

CREATE TABLE IF NOT EXISTS payment_transactions (
    id UUID PRIMARY KEY,
    registration_id UUID NOT NULL REFERENCES onboarding_registrations(id),
    organization_id UUID,
    razorpay_order_id VARCHAR(80) NOT NULL UNIQUE,
    razorpay_payment_id VARCHAR(80),
    razorpay_signature VARCHAR(255),
    expected_amount_paise BIGINT NOT NULL,
    captured_amount_paise BIGINT,
    currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    status VARCHAR(32) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL UNIQUE,
    verified_via VARCHAR(32),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_payment_tx_reg_id ON payment_transactions(registration_id);

CREATE TABLE IF NOT EXISTS processed_webhook_events (
    id UUID PRIMARY KEY,
    event_id VARCHAR(128) NOT NULL UNIQUE,
    event_type VARCHAR(64) NOT NULL,
    razorpay_order_id VARCHAR(80),
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tenant_provisioning_saga_logs (
    id UUID PRIMARY KEY,
    registration_id UUID NOT NULL UNIQUE REFERENCES onboarding_registrations(id),
    organization_id UUID NOT NULL REFERENCES organizations(id),
    tenant_schema VARCHAR(48) NOT NULL,
    current_step VARCHAR(64) NOT NULL,
    saga_status VARCHAR(40) NOT NULL,
    payment_and_wallet_committed BOOLEAN NOT NULL DEFAULT FALSE,
    core_schema_ready BOOLEAN NOT NULL DEFAULT FALSE,
    ai_schema_ready BOOLEAN NOT NULL DEFAULT FALSE,
    integration_schema_ready BOOLEAN NOT NULL DEFAULT FALSE,
    retry_count INT NOT NULL DEFAULT 0,
    last_error VARCHAR(500),
    next_retry_at TIMESTAMP WITH TIME ZONE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_saga_logs_status ON tenant_provisioning_saga_logs(saga_status, next_retry_at);
