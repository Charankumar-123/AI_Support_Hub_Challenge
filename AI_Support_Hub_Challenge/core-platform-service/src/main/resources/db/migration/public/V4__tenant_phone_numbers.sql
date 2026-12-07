-- ============================================================================
-- V4: Global Multi-Tenant Phone Number Routing Directory ('public' schema)
--   Maps E.164 support phone numbers (e.g., +14155550101, +918045670001)
--   uniquely to an Organization / tenant_key so a single global Twilio/Exotel
--   webhook (/api/v1/voice/public/twilio/incoming) routes calls automatically.
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.tenant_phone_numbers (
    phone_number_e164 VARCHAR(32) PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES public.organizations(id) ON DELETE CASCADE,
    tenant_key VARCHAR(40) NOT NULL,
    channel_type VARCHAR(32) NOT NULL,
    provider_name VARCHAR(64) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_tenant_phone_numbers_org_channel
    ON public.tenant_phone_numbers(organization_id, channel_type);
