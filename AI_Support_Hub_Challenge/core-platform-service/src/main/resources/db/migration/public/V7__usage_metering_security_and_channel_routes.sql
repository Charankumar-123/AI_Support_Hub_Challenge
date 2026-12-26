-- ============================================================================
-- V7: Phase 6-9 Public Control Plane Quotas, Usage Metering, Lockout & Routes
-- ============================================================================

ALTER TABLE public.subscriptions
    ADD COLUMN IF NOT EXISTS monthly_conversation_limit BIGINT NOT NULL DEFAULT 1000,
    ADD COLUMN IF NOT EXISTS monthly_voice_minutes_limit INT NOT NULL DEFAULT 500,
    ADD COLUMN IF NOT EXISTS monthly_whatsapp_limit BIGINT NOT NULL DEFAULT 5000,
    ADD COLUMN IF NOT EXISTS monthly_email_limit BIGINT NOT NULL DEFAULT 5000,
    ADD COLUMN IF NOT EXISTS storage_limit_mb BIGINT NOT NULL DEFAULT 2048;

UPDATE public.subscriptions
SET monthly_conversation_limit = CASE
        WHEN UPPER(plan_code) = 'ENTERPRISE' THEN 100000
        WHEN UPPER(plan_code) = 'GROWTH' THEN 10000
        ELSE 1000
    END,
    monthly_voice_minutes_limit = CASE
        WHEN UPPER(plan_code) = 'ENTERPRISE' THEN 5000
        WHEN UPPER(plan_code) = 'GROWTH' THEN 1000
        ELSE 250
    END,
    monthly_whatsapp_limit = CASE
        WHEN UPPER(plan_code) = 'ENTERPRISE' THEN 50000
        WHEN UPPER(plan_code) = 'GROWTH' THEN 10000
        ELSE 1500
    END,
    monthly_email_limit = CASE
        WHEN UPPER(plan_code) = 'ENTERPRISE' THEN 50000
        WHEN UPPER(plan_code) = 'GROWTH' THEN 10000
        ELSE 1500
    END,
    storage_limit_mb = CASE
        WHEN UPPER(plan_code) = 'ENTERPRISE' THEN 51200
        WHEN UPPER(plan_code) = 'GROWTH' THEN 10240
        ELSE 2048
    END;

ALTER TABLE public.platform_users
    ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS locked_until TIMESTAMP WITH TIME ZONE;

CREATE TABLE IF NOT EXISTS public.tenant_monthly_usage (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES public.organizations(id) ON DELETE CASCADE,
    usage_month VARCHAR(7) NOT NULL,
    conversations_count BIGINT NOT NULL DEFAULT 0,
    ai_turns_count BIGINT NOT NULL DEFAULT 0,
    ai_tokens_used BIGINT NOT NULL DEFAULT 0,
    voice_seconds_used BIGINT NOT NULL DEFAULT 0,
    whatsapp_messages_count BIGINT NOT NULL DEFAULT 0,
    email_messages_count BIGINT NOT NULL DEFAULT 0,
    storage_bytes_used BIGINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (organization_id, usage_month)
);

CREATE INDEX IF NOT EXISTS idx_tenant_monthly_usage_org ON public.tenant_monthly_usage(organization_id, usage_month DESC);

CREATE TABLE IF NOT EXISTS public.tenant_channel_routes (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES public.organizations(id) ON DELETE CASCADE,
    tenant_key VARCHAR(40) NOT NULL,
    channel_type VARCHAR(32) NOT NULL,
    routing_key VARCHAR(180) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (channel_type, routing_key)
);

CREATE INDEX IF NOT EXISTS idx_tenant_channel_routes_org ON public.tenant_channel_routes(organization_id, channel_type);
