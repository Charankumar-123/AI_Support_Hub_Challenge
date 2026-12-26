-- ============================================================================
-- V3: Additional E-Commerce Read-Only Support Capabilities in Global Catalog
-- ============================================================================

INSERT INTO tool_definitions (id, name, category, description, default_risk_level, requires_confirmation, requires_verified_identity, timeout_ms)
VALUES
    ('10000000-0000-0000-0000-000000000015', 'get_customer_profile', 'ECOMMERCE', 'Retrieve verified customer profile details from storefront', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000016', 'list_orders', 'ECOMMERCE', 'List recent orders placed by the verified customer', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000017', 'get_order_tracking', 'ECOMMERCE', 'Retrieve live carrier, tracking number, and estimated delivery date for an order', 'LOW', FALSE, 'OTP_OR_AUTHENTICATED_SESSION', 4000),
    ('10000000-0000-0000-0000-000000000018', 'get_product', 'ECOMMERCE', 'Retrieve product details, pricing, and stock availability', 'LOW', FALSE, 'NONE', 4000),
    ('10000000-0000-0000-0000-000000000019', 'search_products', 'ECOMMERCE', 'Search storefront products by name or category for stock and price', 'LOW', FALSE, 'NONE', 4000)
ON CONFLICT (id) DO NOTHING;
