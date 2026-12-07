CREATE TABLE IF NOT EXISTS public.platform_llm_settings (
    id VARCHAR(50) PRIMARY KEY,
    active_provider VARCHAR(40) NOT NULL,
    active_model VARCHAR(120) NOT NULL,
    updated_by VARCHAR(150),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
