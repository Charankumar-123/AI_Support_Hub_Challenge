-- ============================================================================
-- Global Tunnel Cluster Metadata in 'public' schema of integration_tunnel_db
-- Zero tenant business data resides in 'public'.
-- ============================================================================

CREATE TABLE IF NOT EXISTS connector_cluster_nodes (
    id UUID PRIMARY KEY,
    node_name VARCHAR(100) NOT NULL UNIQUE,
    region VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ONLINE',
    active_tunnels INT NOT NULL DEFAULT 0,
    last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO connector_cluster_nodes (id, node_name, region, status, active_tunnels)
VALUES ('20000000-0000-0000-0000-000000000001', 'tunnel-gateway-ap-south-1a', 'ap-south-1', 'ONLINE', 0)
ON CONFLICT (id) DO NOTHING;
