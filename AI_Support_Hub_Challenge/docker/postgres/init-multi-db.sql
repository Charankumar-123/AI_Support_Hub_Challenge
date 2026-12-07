-- ============================================================================
-- Multi-Database Initialization for Universal AI Support Platform
-- Creates the 3 isolated service databases (Database-Per-Service Architecture):
--   1. core_platform_db        (Owned by 2. core-platform-service)
--   2. ai_knowledge_db         (Owned by 3. ai-rag-policy-service)
--   3. integration_tunnel_db   (Owned by 4. integration-tunnel-service)
-- ============================================================================

SELECT 'CREATE DATABASE ai_knowledge_db'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'ai_knowledge_db')\gexec

SELECT 'CREATE DATABASE integration_tunnel_db'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'integration_tunnel_db')\gexec

\c core_platform_db
CREATE EXTENSION IF NOT EXISTS "uuid-ossp" SCHEMA public;
CREATE EXTENSION IF NOT EXISTS "pgcrypto" SCHEMA public;

\c ai_knowledge_db
CREATE EXTENSION IF NOT EXISTS "uuid-ossp" SCHEMA public;
CREATE EXTENSION IF NOT EXISTS "pgcrypto" SCHEMA public;
CREATE EXTENSION IF NOT EXISTS "pg_trgm" SCHEMA public;
CREATE EXTENSION IF NOT EXISTS "vector" SCHEMA public;

\c integration_tunnel_db
CREATE EXTENSION IF NOT EXISTS "uuid-ossp" SCHEMA public;
CREATE EXTENSION IF NOT EXISTS "pgcrypto" SCHEMA public;
