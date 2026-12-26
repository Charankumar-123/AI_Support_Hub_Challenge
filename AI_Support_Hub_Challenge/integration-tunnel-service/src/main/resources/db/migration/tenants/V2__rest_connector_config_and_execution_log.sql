-- ============================================================================
-- V2: Configurable Outbound REST Integration Base URL & HTTP Method Mapping
-- ============================================================================

ALTER TABLE integrations
    ADD COLUMN IF NOT EXISTS base_url VARCHAR(500),
    ADD COLUMN IF NOT EXISTS auth_header_name VARCHAR(80),
    ADD COLUMN IF NOT EXISTS secret_reference VARCHAR(255);

ALTER TABLE integration_mappings
    ADD COLUMN IF NOT EXISTS http_method VARCHAR(16) NOT NULL DEFAULT 'GET';

CREATE INDEX IF NOT EXISTS idx_integration_mappings_tool_name
    ON integration_mappings(LOWER(tool_name));
