-- ============================================================================
-- Global Tool Catalog in 'public' schema of ai_knowledge_db
-- Zero tenant business data resides in 'public'.
-- ============================================================================

CREATE TABLE IF NOT EXISTS tool_definitions (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    category VARCHAR(50) NOT NULL,
    description VARCHAR(500) NOT NULL,
    default_risk_level VARCHAR(32) NOT NULL,
    requires_confirmation BOOLEAN NOT NULL DEFAULT FALSE,
    requires_verified_identity VARCHAR(64) NOT NULL DEFAULT 'OTP_OR_AUTHENTICATED_SESSION',
    timeout_ms INT NOT NULL DEFAULT 5000,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_tool_definitions_category ON tool_definitions(category);

-- Seed Standardized Industry Capability Templates (SRS Section 7.2)
INSERT INTO tool_definitions (id, name, category, description, default_risk_level, requires_confirmation, requires_verified_identity, timeout_ms)
VALUES
    ('10000000-0000-0000-0000-000000000001', 'get_order', 'ECOMMERCE', 'Retrieve customer order and line-item shipment details', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000002', 'cancel_order', 'ECOMMERCE', 'Cancel an eligible customer order with dynamic refund method selection', 'MEDIUM', TRUE, 'OTP_OR_AUTHENTICATED_SESSION', 5000),
    ('10000000-0000-0000-0000-000000000003', 'update_delivery_address', 'ECOMMERCE', 'Update shipping destination for an unshipped order', 'MEDIUM', TRUE, 'OTP_OR_AUTHENTICATED_SESSION', 5000),
    ('10000000-0000-0000-0000-000000000004', 'check_refund_status', 'ECOMMERCE', 'Check payment refund settlement status', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000005', 'get_booking', 'HOSPITALITY', 'Retrieve hotel guest reservation and room assignment details', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000006', 'create_room_service_request', 'HOSPITALITY', 'Place an in-room dining or amenity request', 'MEDIUM', TRUE, 'OTP_OR_AUTHENTICATED_SESSION', 5000),
    ('10000000-0000-0000-0000-000000000007', 'create_housekeeping_request', 'HOSPITALITY', 'Dispatch housekeeping or maintenance task for guest room', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000008', 'get_appointment', 'HEALTHCARE', 'Retrieve patient clinical appointment schedule', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000009', 'reschedule_appointment', 'HEALTHCARE', 'Reschedule patient appointment via authorized HIS slot workflow', 'MEDIUM', TRUE, 'OTP_OR_AUTHENTICATED_SESSION', 5000),
    ('10000000-0000-0000-0000-000000000010', 'check_report_status', 'HEALTHCARE', 'Check whether diagnostic lab report is ready for patient download', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000011', 'get_account_status', 'ITSM', 'Inspect employee identity and lock status', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000012', 'initiate_password_reset', 'ITSM', 'Trigger approved self-service account unlock and password reset', 'MEDIUM', TRUE, 'OTP_OR_AUTHENTICATED_SESSION', 5000),
    ('10000000-0000-0000-0000-000000000013', 'create_ticket', 'GENERIC_SUPPORT', 'Create an escalated support ticket in core-platform-service', 'LOW', FALSE, 'NONE', 4000),
    ('10000000-0000-0000-0000-000000000014', 'get_ticket_status', 'GENERIC_SUPPORT', 'Check status and SLA timer of an existing support ticket', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000)
ON CONFLICT (id) DO NOTHING;
