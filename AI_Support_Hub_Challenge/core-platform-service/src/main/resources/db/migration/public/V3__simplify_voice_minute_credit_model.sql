-- ============================================================================
-- V3: Simplify Credit Model to 1 Credit = 1 Voice Minute (Exact Pro-Rata)
--   - Voice Support (Phone & Web Voice): 1.00 credit / connected minute (exact pro-rata, 2 decimals)
--   - Text Chat, WhatsApp, Email: 0.00 credits (included free in base plan)
--   - Business Tool / @SupportAction Executions: 0.00 extra credits (no tool surcharges)
-- ============================================================================

ALTER TABLE public.credit_wallets
    ALTER COLUMN available_credits TYPE NUMERIC(12, 2) USING available_credits::NUMERIC(12, 2),
    ALTER COLUMN reserved_credits TYPE NUMERIC(12, 2) USING reserved_credits::NUMERIC(12, 2),
    ALTER COLUMN lifetime_granted_credits TYPE NUMERIC(12, 2) USING lifetime_granted_credits::NUMERIC(12, 2),
    ALTER COLUMN lifetime_consumed_credits TYPE NUMERIC(12, 2) USING lifetime_consumed_credits::NUMERIC(12, 2),
    ALTER COLUMN auto_recharge_threshold TYPE NUMERIC(12, 2) USING auto_recharge_threshold::NUMERIC(12, 2),
    ALTER COLUMN auto_recharge_amount TYPE NUMERIC(12, 2) USING auto_recharge_amount::NUMERIC(12, 2);

ALTER TABLE public.credit_ledger_entries
    ALTER COLUMN credit_delta TYPE NUMERIC(12, 2) USING credit_delta::NUMERIC(12, 2),
    ALTER COLUMN balance_after TYPE NUMERIC(12, 2) USING balance_after::NUMERIC(12, 2);

-- Update subscription plans to clear Voice Minute allocations (1 Credit = 1 Voice Minute)
UPDATE public.subscription_plans
SET included_monthly_credits = 500,
    tagline = '500 Voice Minutes/mo (1 Credit = 1 Min) + Unlimited Free Text Chat, WhatsApp, Email & Tool Actions'
WHERE plan_code = 'STARTER';

UPDATE public.subscription_plans
SET included_monthly_credits = 2000,
    tagline = '2,000 Voice Minutes/mo (1 Credit = 1 Min) + Unlimited Free Text Chat, WhatsApp, Email & Outbound mTLS Connector'
WHERE plan_code = 'GROWTH';

UPDATE public.subscription_plans
SET included_monthly_credits = 6000,
    tagline = '6,000 Voice Minutes/mo (1 Credit = 1 Min) + Dedicated Schema Isolation, Multi-LLM Router & Compliance Audit'
WHERE plan_code = 'ENTERPRISE';

-- Update top-up packs to simple Voice Minute Credit Packs
UPDATE public.credit_topup_packs
SET display_name = '+500 Voice Minute Credits',
    credits = 500,
    price_paise = 199900,
    price_usd = 24,
    bonus_percentage = 0
WHERE pack_code = 'PACK_5K';

UPDATE public.credit_topup_packs
SET display_name = '+2,500 Voice Minute Credits (10% Bonus)',
    credits = 2750,
    price_paise = 899900,
    price_usd = 108,
    bonus_percentage = 10
WHERE pack_code = 'PACK_25K';

UPDATE public.credit_topup_packs
SET display_name = '+10,000 Voice Minute Credits (20% Bonus)',
    credits = 12000,
    price_paise = 3199900,
    price_usd = 385,
    bonus_percentage = 20
WHERE pack_code = 'PACK_100K';

-- Simplify Rate Cards: Strictly 1.00 Credit = 1 Connected Voice Minute (Exact Pro-Rata)
UPDATE public.credit_rate_cards
SET display_name = 'Real-Time Voice Support (Phone & Web Voice)',
    credits_per_unit = 1.00,
    unit_label = 'per minute',
    charge_policy = '1.00 credit per connected voice minute, billed exact pro-rata to the second (e.g. 90s = 1.50 credits)',
    is_active = TRUE,
    updated_at = CURRENT_TIMESTAMP
WHERE usage_category = 'VOICE_MINUTE';

UPDATE public.credit_rate_cards
SET credits_per_unit = 0.00,
    charge_policy = 'Included FREE in base plan (0.00 credits)',
    is_active = FALSE,
    updated_at = CURRENT_TIMESTAMP
WHERE usage_category IN ('AI_TURN_PLATFORM_LLM', 'AI_TURN_BYOK', 'TOOL_EXECUTION_SUCCEEDED', 'OTP_SMS', 'RAG_DOCUMENT_BATCH');

INSERT INTO public.credit_rate_cards (usage_category, display_name, credits_per_unit, unit_label, charge_policy, is_active, updated_at)
VALUES
    ('OMNICHANNEL_TEXT_CHAT', 'Text Chat, WhatsApp & Email Support', 0.00, 'unlimited', 'Included FREE in all plans (0.00 credits)', TRUE, CURRENT_TIMESTAMP),
    ('BUSINESS_TOOL_ACTION', 'Client Workflow & @SupportAction Execution', 0.00, 'unlimited', 'Included FREE — zero surcharge for tool calls or ticket creation', TRUE, CURRENT_TIMESTAMP)
ON CONFLICT (usage_category) DO UPDATE
SET display_name = EXCLUDED.display_name,
    credits_per_unit = EXCLUDED.credits_per_unit,
    unit_label = EXCLUDED.unit_label,
    charge_policy = EXCLUDED.charge_policy,
    is_active = EXCLUDED.is_active,
    updated_at = CURRENT_TIMESTAMP;
