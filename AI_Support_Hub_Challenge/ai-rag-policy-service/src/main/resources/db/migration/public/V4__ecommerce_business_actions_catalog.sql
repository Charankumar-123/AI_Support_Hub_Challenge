-- ============================================================================
-- V4: Phase 3 E-Commerce Business Actions Catalog in Global 'public' Schema
--     (Cancel Order & Update Delivery Address already seeded in V1)
-- ============================================================================

INSERT INTO tool_definitions (id, name, category, description, default_risk_level, requires_confirmation, requires_verified_identity, timeout_ms)
VALUES
    ('10000000-0000-0000-0000-000000000020', 'create_return', 'ECOMMERCE', 'Start an approved return request for a delivered order within the return window', 'MEDIUM', TRUE, 'OTP_OR_AUTHENTICATED_SESSION', 5000),
    ('10000000-0000-0000-0000-000000000021', 'request_refund', 'ECOMMERCE', 'Initiate approved refund workflow for an eligible paid order', 'HIGH', TRUE, 'OTP_OR_AUTHENTICATED_SESSION', 5000),
    ('10000000-0000-0000-0000-000000000022', 'resend_invoice', 'ECOMMERCE', 'Resend order invoice to the verified customer email address', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000023', 'create_complaint', 'ECOMMERCE', 'Raise a delivery or fulfillment complaint linked to a verified customer order', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000024', 'create_general_complaint', 'ECOMMERCE', 'Raise a general delivery or support complaint for the verified customer', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000025', 'check_availability', 'ECOMMERCE', 'Check real-time product inventory stock availability by product ID', 'LOW', FALSE, 'NONE', 4000)
ON CONFLICT (id) DO NOTHING;
