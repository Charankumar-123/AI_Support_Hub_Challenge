-- ============================================================================
-- Tenant-Isolated Integrations, Mappings & Outbound Connectors Schema (tenant_<id>)
-- Migrated programmatically into each tenant_<key> schema in integration_tunnel_db.
-- ============================================================================

CREATE TABLE IF NOT EXISTS integrations (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    integration_type VARCHAR(40) NOT NULL,
    auth_strategy VARCHAR(64) NOT NULL,
    transport_mode VARCHAR(64) NOT NULL,
    sdk_key_id VARCHAR(100) NOT NULL UNIQUE,
    health_status VARCHAR(40) NOT NULL DEFAULT 'READY_FOR_BOOT_SYNC',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS integration_mappings (
    id UUID PRIMARY KEY,
    integration_id UUID NOT NULL REFERENCES integrations(id),
    tool_name VARCHAR(100) NOT NULL,
    execution_mode VARCHAR(40) NOT NULL,
    auth_strategy VARCHAR(64) NOT NULL,
    endpoint_or_action VARCHAR(255) NOT NULL,
    request_transform_template TEXT,
    response_transform_template TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_integration_mappings_int_id ON integration_mappings(integration_id);

CREATE TABLE IF NOT EXISTS connectors (
    id UUID PRIMARY KEY,
    integration_id UUID NOT NULL REFERENCES integrations(id),
    connector_name VARCHAR(120) NOT NULL,
    transport_protocol VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL,
    secret_reference VARCHAR(255) NOT NULL,
    last_heartbeat_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_connectors_integration_id ON connectors(integration_id);

CREATE TABLE IF NOT EXISTS inbound_webhook_events (
    id UUID PRIMARY KEY,
    integration_id UUID NOT NULL REFERENCES integrations(id),
    external_event_id VARCHAR(128) NOT NULL UNIQUE,
    signature_verified BOOLEAN NOT NULL DEFAULT FALSE,
    payload TEXT NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
