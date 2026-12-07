-- ============================================================================
-- V2: Platform-Level RBAC, Granular Functionality Matrix, Refresh Token Rotation,
--     and Dynamic Lifecycle Columns for Subscription Plans & Credit Catalog
--     ('public' schema in core_platform_db)
-- ============================================================================

-- 1. Granular Platform Functionalities (Feature Authorities)
CREATE TABLE IF NOT EXISTS platform_functionalities (
    code VARCHAR(64) PRIMARY KEY,
    module_name VARCHAR(64) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    description VARCHAR(300) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0
);

INSERT INTO platform_functionalities (code, module_name, display_name, description, sort_order) VALUES
    ('PLATFORM_USER_VIEW', 'Platform IAM', 'View Platform Users', 'List and inspect platform staff accounts, roles, and assigned functionalities', 10),
    ('PLATFORM_USER_MANAGE', 'Platform IAM', 'Manage Platform Users & Access', 'Create platform staff, assign roles, suspend accounts, and grant/revoke per-user functionalities', 11),
    ('PLATFORM_ROLE_MANAGE', 'Platform IAM', 'Inspect & Configure Platform Roles', 'View role baseline functionality mappings and platform governance policies', 12),
    ('PLAN_CATALOG_VIEW', 'Billing Catalog', 'View Plans & Credit Catalog', 'View all active and inactive subscription plans, credit packs, and usage rate cards', 20),
    ('PLAN_CATALOG_MANAGE', 'Billing Catalog', 'Create & Edit Subscription Plans', 'Add, edit, price, and activate/deactivate subscription plans', 21),
    ('CREDIT_PACK_MANAGE', 'Billing Catalog', 'Create & Edit Credit Top-Up Packs', 'Add, edit, price, and configure bonus percentages on credit top-up packs', 22),
    ('CREDIT_RATE_CARD_MANAGE', 'Billing Catalog', 'Edit Usage Credit Rate Cards', 'Configure credit consumption weights per AI turn, verified action, voice minute, and OTP', 23),
    ('BILLING_TRANSACTION_VIEW', 'Billing & Ledger', 'View Payment Transactions', 'Audit Razorpay payment orders, capture methods, and settlement history', 24),
    ('TENANT_REGISTRY_VIEW', 'Tenant Governance', 'View Organizations Directory', 'Browse provisioned tenant organizations, plan tiers, and credit balances', 30),
    ('TENANT_STATUS_MANAGE', 'Tenant Governance', 'Suspend / Activate Organizations', 'Change organization lifecycle status (ACTIVE / SUSPENDED)', 31),
    ('PROVISIONING_SAGA_VIEW', 'Infra Operations', 'Monitor Provisioning Sagas', 'Inspect 3-database schema provisioning progress and failure logs across tenants', 40),
    ('PROVISIONING_SAGA_RETRY', 'Infra Operations', 'Retry Failed Provisioning Sagas', 'Trigger manual self-healing retry for tenants in FAILED_RETRYABLE state', 41),
    ('SYSTEM_HEALTH_VIEW', 'Infra Operations', 'Monitor Platform Health & Discovery', 'Inspect Eureka-registered microservice instances, ports, and operational metrics', 42),
    ('ONBOARDING_REGISTRATION_VIEW', 'Support Ops', 'View Onboarding Pipeline', 'Monitor pending, captured, and completed organization onboarding registrations', 50)
ON CONFLICT (code) DO NOTHING;

-- 2. Platform-Level Roles (SRS Section 4.1)
CREATE TABLE IF NOT EXISTS platform_roles (
    role_code VARCHAR(48) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description VARCHAR(300) NOT NULL,
    is_system_role BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO platform_roles (role_code, display_name, description, is_system_role) VALUES
    ('PLATFORM_SUPER_ADMIN', 'Platform Super Admin', 'Full governance of platform configuration, platform staff, roles, functionality overrides, and security policies', TRUE),
    ('PLATFORM_OPERATIONS_ADMIN', 'Platform Operations Admin', 'Monitor infrastructure health, Eureka service registry, provisioning sagas, and tenant lifecycle', TRUE),
    ('SUBSCRIPTION_ADMIN', 'Subscription Admin', 'Manage subscription plans, pricing tiers, credit top-up packs, rate cards, and payment transactions', TRUE),
    ('PLATFORM_SUPPORT_AGENT', 'Platform Support Agent', 'Assist onboarding organizations with read-only visibility into tenants, sagas, plans, and transactions', TRUE)
ON CONFLICT (role_code) DO NOTHING;

-- 3. Default Role -> Functionality Baseline Matrix
CREATE TABLE IF NOT EXISTS platform_role_functionalities (
    role_code VARCHAR(48) NOT NULL REFERENCES platform_roles(role_code),
    functionality_code VARCHAR(64) NOT NULL REFERENCES platform_functionalities(code),
    PRIMARY KEY (role_code, functionality_code)
);

-- PLATFORM_SUPER_ADMIN gets all 14 functionalities
INSERT INTO platform_role_functionalities (role_code, functionality_code)
SELECT 'PLATFORM_SUPER_ADMIN', code FROM platform_functionalities
ON CONFLICT DO NOTHING;

-- PLATFORM_OPERATIONS_ADMIN defaults
INSERT INTO platform_role_functionalities (role_code, functionality_code) VALUES
    ('PLATFORM_OPERATIONS_ADMIN', 'PLAN_CATALOG_VIEW'),
    ('PLATFORM_OPERATIONS_ADMIN', 'TENANT_REGISTRY_VIEW'),
    ('PLATFORM_OPERATIONS_ADMIN', 'TENANT_STATUS_MANAGE'),
    ('PLATFORM_OPERATIONS_ADMIN', 'PROVISIONING_SAGA_VIEW'),
    ('PLATFORM_OPERATIONS_ADMIN', 'PROVISIONING_SAGA_RETRY'),
    ('PLATFORM_OPERATIONS_ADMIN', 'SYSTEM_HEALTH_VIEW'),
    ('PLATFORM_OPERATIONS_ADMIN', 'ONBOARDING_REGISTRATION_VIEW')
ON CONFLICT DO NOTHING;

-- SUBSCRIPTION_ADMIN defaults
INSERT INTO platform_role_functionalities (role_code, functionality_code) VALUES
    ('SUBSCRIPTION_ADMIN', 'PLAN_CATALOG_VIEW'),
    ('SUBSCRIPTION_ADMIN', 'PLAN_CATALOG_MANAGE'),
    ('SUBSCRIPTION_ADMIN', 'CREDIT_PACK_MANAGE'),
    ('SUBSCRIPTION_ADMIN', 'CREDIT_RATE_CARD_MANAGE'),
    ('SUBSCRIPTION_ADMIN', 'BILLING_TRANSACTION_VIEW'),
    ('SUBSCRIPTION_ADMIN', 'TENANT_REGISTRY_VIEW'),
    ('SUBSCRIPTION_ADMIN', 'TENANT_STATUS_MANAGE'),
    ('SUBSCRIPTION_ADMIN', 'ONBOARDING_REGISTRATION_VIEW')
ON CONFLICT DO NOTHING;

-- PLATFORM_SUPPORT_AGENT defaults
INSERT INTO platform_role_functionalities (role_code, functionality_code) VALUES
    ('PLATFORM_SUPPORT_AGENT', 'PLAN_CATALOG_VIEW'),
    ('PLATFORM_SUPPORT_AGENT', 'BILLING_TRANSACTION_VIEW'),
    ('PLATFORM_SUPPORT_AGENT', 'TENANT_REGISTRY_VIEW'),
    ('PLATFORM_SUPPORT_AGENT', 'PROVISIONING_SAGA_VIEW'),
    ('PLATFORM_SUPPORT_AGENT', 'SYSTEM_HEALTH_VIEW'),
    ('PLATFORM_SUPPORT_AGENT', 'ONBOARDING_REGISTRATION_VIEW')
ON CONFLICT DO NOTHING;

-- 4. Platform Staff Users (Control Plane)
CREATE TABLE IF NOT EXISTS platform_users (
    id UUID PRIMARY KEY,
    email VARCHAR(160) NOT NULL UNIQUE,
    full_name VARCHAR(120) NOT NULL,
    phone VARCHAR(32),
    password_hash VARCHAR(255) NOT NULL,
    role_code VARCHAR(48) NOT NULL REFERENCES platform_roles(role_code),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    last_login_at TIMESTAMP WITH TIME ZONE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_platform_users_role ON platform_users(role_code);
CREATE INDEX IF NOT EXISTS idx_platform_users_status ON platform_users(status);

-- 5. Per-User Functionality Overrides (GRANT or REVOKE on top of Role Defaults)
CREATE TABLE IF NOT EXISTS platform_user_functionality_overrides (
    id UUID PRIMARY KEY,
    platform_user_id UUID NOT NULL REFERENCES platform_users(id) ON DELETE CASCADE,
    functionality_code VARCHAR(64) NOT NULL REFERENCES platform_functionalities(code),
    override_type VARCHAR(16) NOT NULL, -- 'GRANT' or 'REVOKE'
    granted_by_user_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_platform_user_func_override UNIQUE (platform_user_id, functionality_code)
);

CREATE INDEX IF NOT EXISTS idx_platform_user_overrides_uid ON platform_user_functionality_overrides(platform_user_id);

-- 6. Zero-Trust Refresh Token Rotation & Replay/Theft Detection Store
CREATE TABLE IF NOT EXISTS refresh_tokens (
    id UUID PRIMARY KEY,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    token_family_id UUID NOT NULL,
    user_id UUID NOT NULL,
    user_scope VARCHAR(24) NOT NULL, -- 'PLATFORM' or 'TENANT'
    organization_id UUID,
    tenant_key VARCHAR(48),
    tenant_schema VARCHAR(64),
    email VARCHAR(160) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE,
    replaced_by_token_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_family ON refresh_tokens(token_family_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user ON refresh_tokens(user_id, user_scope);

-- 7. Dynamic Lifecycle Management Columns on Billing Catalog Tables
ALTER TABLE subscription_plans ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE subscription_plans ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE credit_topup_packs ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE credit_topup_packs ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE credit_rate_cards ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE credit_rate_cards ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;
