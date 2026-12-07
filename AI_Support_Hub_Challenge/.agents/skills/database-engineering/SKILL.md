---
name: database-engineering
description: Designs and reviews PostgreSQL schemas, SQL, indexes, migrations, JPA/Hibernate mappings, transaction behavior, query plans, data integrity, and database performance.
---

# Database Engineering

## Discovery & Database Architecture Classification
Inspect database engine/version, schema, migrations, ORM mappings, query patterns, data volume assumptions, and deployment constraints before proposing changes.
**Classify the project across Topology and Tenancy before applying database rules:**
1. **Topology**:
   - **Single-Database Monolith**: All modules share one primary database with clear table/module ownership.
   - **Database-Per-Service Microservices**: Every microservice owns its database exclusively. Cross-service database queries or foreign keys between services are strictly prohibited; respect Single Source of Truth (SSOT) master data boundaries.
2. **Tenancy**:
   - **Single-Tenant / Standard Schema** *(applies to Single-Tenant Monoliths, Single-Tenant Microservices, or Multi-Tenant Control Plane databases)*: Standard schema (`public` or dedicated app schema) with traditional Flyway (`spring.flyway.enabled: true`, `classpath:db/migration`) and `hibernate.ddl-auto: validate` (or `none`). Scope user-owned queries by `WHERE user_id = :sessionUserId`.
   - **Multi-Tenant Schema-Per-Tenant** *(applies when physical per-tenant schema isolation is required)*: Every tenant has an isolated `tenant_<identifier>` schema inside domain databases, and the PostgreSQL `public` schema MUST remain **100% empty of tenant business data**.
   - **Multi-Tenant Shared-Schema Discriminator** *(applies when row-level tenant isolation is used)*: Standard Flyway (`spring.flyway.enabled: true`) with mandatory `tenant_id` discriminator columns, composite indexes prefixed by `tenant_id`, and strict `WHERE tenant_id = :sessionTenantId` filtering.

## Schema design & Multi-Tenancy
- **Database-Per-Service Autonomy (Microservices)**: Never share tables or foreign keys across microservice boundaries.
- **Schema-Per-Tenant Isolation (When Schema-Per-Tenant Multi-Tenancy Is Used)**:
  - **Absolute `public` Schema Cleanliness**: No tenant business tables, transactions, invoices, orders, or tenant-specific data may ever reside in `public`. Reserve `public` exclusively for shared PostgreSQL extensions (`uuid-ossp`, `pgcrypto`, `pg_trgm`) or system helper functions.
  - **Defensive DDL Guard**: Execute `REVOKE CREATE ON SCHEMA public FROM PUBLIC;` in production/staging deployment scripts so un-namespaced queries can never accidentally create tables in `public`.
  - **Control Plane vs. Data Plane**: Control Plane databases hold global tenant registries, subscription plans, and platform admins (no `tenant_%` schemas); Domain Data Plane databases hold strictly `tenant_<identifier>` schemas.
- Model entities and relationships according to domain invariants; entities should extend shared audit superclasses (`CommonAuditEntity` with `@EntityListeners(AuditableEntityListener.class)`) where established.
- Use primary keys, foreign keys, unique constraints, check constraints, and not-null constraints where appropriate.
- Choose data types deliberately, storing all timestamps in UTC (`TIMESTAMPTZ` / ISO-8601 UTC `'Z'`).
- Define user ownership (`user_id`) and, where multi-tenant, tenant ownership (`tenant_id`) constraints consistently.
- Avoid redundant data unless denormalization is justified and maintained safely.

## SQL, JPA/Hibernate & Query Performance (All Projects)
- Inspect the actual query and, when available, `EXPLAIN (ANALYZE, BUFFERS)` output.
- **Mandatory Pagination**: Unbounded `findAll()` on business domain entities is strictly prohibited. Always accept `Pageable` (`page`, `size`, `sort`), cap `size <= 100`, and return paged containers (`Page<T>` / `Slice<T>` wrapped in `PagedResponse<T>`). Use keyset pagination when offset pagination is unsuitable for large datasets.
- **Absolute Prohibition of Unbounded `FetchType.EAGER` & N+1 Prevention**:
  - Default all JPA associations (`@ManyToOne`, `@OneToMany`, etc.) to `FetchType.LAZY`.
  - Never execute database queries inside loops. Use explicit `@EntityGraph(attributePaths = {...})` or JPQL `JOIN FETCH` when relation hydration is required.
  - Configure `spring.jpa.properties.hibernate.default_batch_fetch_size: 30` in `application.yml` to batch lazy proxy/collection loads into `WHERE id IN (?, ?, ...)` queries.
- **Mandatory Indexing Strategy**:
  - Define explicit B-Tree indexes in migration scripts on all foreign key columns (`*_id`), tenant identifiers (`tenant_id` when applicable), status/lifecycle filters (`status`, `is_active`, `is_deleted`), and timestamp range columns (`created_at`, `scheduled_at`).
  - Create composite indexes following leftmost prefix rules for multi-column filter/sort queries.
- Verify row counts, cardinality, and execution plans instead of guessing.

## Transactions and concurrency
- Keep transactions short and explicit; annotate query-only service methods with `@Transactional(readOnly = true)`.
- Avoid external network calls (HTTP, gRPC, push notifications, third-party APIs) inside database transactions.
- Protect limited-resource mutations (slot booking, wallet deduction, inventory reservation) against race conditions using Optimistic Locking (`@Version`), Pessimistic Locking (`@Lock(LockModeType.PESSIMISTIC_WRITE)`), or Redis Redlock.
- Enforce important invariants in the database when appropriate, not only in application code.

## Migrations and safety
- Use Flyway or Liquibase as the schema source of truth. Never rely on `hibernate.ddl-auto: update` or auto-DDL in production.
- **Traditional Flyway (Single-Tenant Monolith, Single-Tenant Microservice, Control Plane, or Shared-Schema Multi-Tenant)**:
  - Use `spring.flyway.enabled: true` with versioned scripts in `src/main/resources/db/migration/` (`V1__...sql`, `V2__...sql`) and `hibernate.ddl-auto: validate` (or `none`).
- **Schema-Per-Tenant Flyway Architecture (Only When Schema-Per-Tenant Multi-Tenancy Is Used)**:
  1. **Disable Global Spring Flyway**: Set `spring.flyway.enabled: false` and `spring.jpa.hibernate.ddl-auto: none` in `application.yml` so Flyway never runs against `public` at boot.
  2. **Dedicated Migration Location**: Store un-prefixed SQL scripts in `src/main/resources/db/migration/tenants/` (`V1__init_...sql`, `V2__...sql`). Never hardcode schema prefixes in SQL table names.
  3. **Programmatic Migration on Provisioning**:
     ```java
     Flyway.configure()
         .dataSource(dataSource)
         .schemas(schemaName)
         .defaultSchema(schemaName)
         .locations("classpath:db/migration/tenants")
         .baselineOnMigrate(true)
         .table("flyway_schema_history")
         .load()
         .migrate();
     ```
  4. **Startup Tenant Migration Runner**: Include an `ApplicationRunner` (`TenantFlywayMigrationRunner`) that queries `information_schema.schemata WHERE schema_name LIKE 'tenant_%'` at startup and applies pending migrations across all existing tenant schemas, keeping `flyway_schema_history` strictly inside each `tenant_<identifier>` schema.
- Prefer backward-compatible expand-and-contract changes for deployed systems.
- For large PostgreSQL tables, assess lock impact, index build strategy, table rewrites, and deployment duration.
- Never run destructive data changes without explicit approval, backup/rollback planning, and environment confirmation.

## Deliverable
Provide the diagnosis, evidence, recommended change, expected trade-offs, and validation steps. Do not invent execution-plan results or benchmark improvements.
