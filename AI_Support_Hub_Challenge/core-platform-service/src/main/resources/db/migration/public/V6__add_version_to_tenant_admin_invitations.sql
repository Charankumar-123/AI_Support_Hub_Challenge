-- ============================================================================
-- V6: Add optimistic locking 'version' column required by CommonAuditEntity
-- ============================================================================

ALTER TABLE public.tenant_admin_invitations
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
