-- ============================================================================
-- V5: Phase 1 & Phase 2 Organization Lifecycle, AI Usage Limits & Invitations
--     ('public' control plane schema in core_platform_db)
-- ============================================================================

ALTER TABLE public.organizations
    ADD COLUMN IF NOT EXISTS admin_email VARCHAR(160),
    ADD COLUMN IF NOT EXISTS suspended_reason VARCHAR(300),
    ADD COLUMN IF NOT EXISTS deactivated_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE public.subscriptions
    ADD COLUMN IF NOT EXISTS ai_monthly_limit_credits BIGINT NOT NULL DEFAULT 10000;

UPDATE public.subscriptions
SET ai_monthly_limit_credits = included_monthly_credits
WHERE ai_monthly_limit_credits = 10000
  AND included_monthly_credits IS NOT NULL
  AND included_monthly_credits <> 10000;

CREATE TABLE IF NOT EXISTS public.tenant_admin_invitations (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES public.organizations(id) ON DELETE CASCADE,
    tenant_key VARCHAR(40) NOT NULL,
    tenant_schema VARCHAR(48) NOT NULL,
    email VARCHAR(160) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    phone VARCHAR(32),
    role_code VARCHAR(48) NOT NULL DEFAULT 'ORG_ADMIN',
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    accepted_at TIMESTAMP WITH TIME ZONE,
    invited_by_user_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_tenant_admin_inv_org
    ON public.tenant_admin_invitations(organization_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_tenant_admin_inv_status
    ON public.tenant_admin_invitations(status, expires_at);
