---
name: code-review
description: Reviews code changes for correctness, regressions, maintainability, security, architecture, performance, concurrency, database behavior, and missing tests, prioritizing actionable findings with evidence.
---

# Code Review

## Review principles
- Review for defects and risks, not personal style preferences.
- Understand the requirements, surrounding code, and **project architecture profile** across both **Topology** (*Monolith / Modular Monolith* vs. *Distributed Microservices*) and **Tenancy** (*Single-Tenant* vs. *Multi-Tenant SaaS*) before judging a diff.
- Prioritize actionable findings. Do not invent defects or report speculative concerns as confirmed bugs.
- Do not modify code during a review-only task.

## Universal Full-Stack Checklist (All Projects)
1. **Correctness**: Acceptance criteria, edge cases, nulls, boundary conditions, error handling.
2. **Security & Access Control**:
   - [ ] **IDOR / BOLA Check**: Is `userId` (and `tenantId` if multi-tenant) extracted strictly from verified session/JWT context (`SecurityContext`) instead of request params/headers?
   - [ ] **Role Authorization**: Does every endpoint have explicit role guards (`@PreAuthorize` / Auth Guard)?
   - [ ] **Data Isolation**: Does the DB query scope by `WHERE user_id = :sessionUserId` (plus `AND tenant_id = :sessionTenantId` in multi-tenant systems)?
   - [ ] **Webhook & Media Security**: Are webhook signatures verified before logic execution, and are protected media files served via pre-signed/authenticated URLs rather than public static paths?
3. **Timezone & Date Synchronization**:
   - [ ] **UTC API Output**: Are backend dates returning ISO-8601 strings ending in `'Z'` (`yyyy-MM-dd'T'HH:mm:ss'Z'`)?
   - [ ] **UTC Client Send**: Is the frontend sending dates formatted with `.toUtc()`?
   - [ ] **Local Client Display**: Is `.toLocal()` applied before displaying dates on UI screens?
4. **Architecture, SOLID, LLD & API Payload Hygiene**:
   - [ ] **SOLID & LLD Patterns**: Does the feature follow SRP, OCP, LSP, ISP, DIP and apply appropriate LLD patterns (Strategy, Factory, State, Observer, Decorator/AOP)?
   - [ ] **Single Responsibility & Line Limits**: Are Controller files $\le 100\text{--}150$ lines, Domain Service files $\le 300$ lines, and UI Views $< 300\text{--}500$ lines ($< 100$ lines per render method)?
   - [ ] **No Naked Entities & Unified Envelope**: Are responses wrapped in `APIResponse<T>` / `PagedResponse<T>` with zero raw JPA entities exposed?
   - [ ] **Two-Tier DTOs**: Do collection/table endpoints return a slim `*SummaryResponseDto` (no child collections or sensitive PII/regulated data) and `GET /{id}` endpoints return `*DetailResponseDto` (with bank accounts, tax IDs, and protected identifiers masked by default)?
   - [ ] **Global Error Handling**: Are errors thrown as domain exceptions (`ApiException`/`AppException`) and caught globally by `@RestControllerAdvice`?
5. **Database Retrieval, Pagination & Indexing**:
   - [ ] **Mandatory Pagination**: Are all collection queries paginated with `Pageable` and capped to `size <= 100` (no unbounded `findAll()`)?
   - [ ] **N+1 Prevention & Batch Fetching**: Are associations `FetchType.LAZY` by default, using `@EntityGraph` / `JOIN FETCH` where needed, with `spring.jpa.properties.hibernate.default_batch_fetch_size: 30` configured?
   - [ ] **Index Coverage & Read-Only Tx**: Are B-Tree/composite indexes created in Flyway migrations for foreign keys, status filters, tenant columns (if multi-tenant), and timestamp ranges? Are read-only service methods annotated with `@Transactional(readOnly = true)`?
   - [ ] **Versioned Migrations**: Are schema changes backed by Flyway/Liquibase scripts (`hibernate.ddl-auto` never set to `update`)?
6. **Concurrency, Resilience & Caching**:
   - [ ] **Race Condition Locking**: Is `@Version` (optimistic), `@Lock` (pessimistic), or Redis Redlock used for shared/limited resources?
   - [ ] **Idempotency Keys**: Are financial/mutation APIs protected with `X-Idempotency-Key` headers?
   - [ ] **Circuit Breakers & Async Offloading**: Are third-party integrations protected with `@CircuitBreaker` and `@Retry`? Are push notifications/emails/audits dispatched asynchronously via `@Async` or queues?
   - [ ] **Cache Invalidation**: Are mutations annotated with `@CacheEvict` / `@CachePut` to clear stale cached data?
7. **Frontend & Mobile Client Robustness (React / Flutter)**:
   - [ ] **No Layout API Storming (JIT Fetching)**: Does the root layout avoid eagerly loading child route/modal data? Does each screen/tab fetch on mount, and do modals/drawers fetch fresh details by ID (`GET /{id}`) when opened? Are low-volatility master catalogs cached in client memory with TTL?
   - [ ] **Controller Disposal**: Are all Flutter controllers (`TextEditingController`, `AnimationController`, `ScrollController`, `StreamSubscription`, `VideoPlayerController`, WebRTC/LiveKit listeners) disposed in `dispose()`?
   - [ ] **Input Debouncing, Null Safety & Configs**: Are search/pagination inputs debounced (300ms)? Are JSON deserializers defensive against null fields (`??`)? Are base URLs/keys sourced from environment variables?
8. **Logging & Data Protection**:
   - [ ] **Log Level & Stack Trace Discipline**: Are `INFO`, `WARN`, `ERROR`, `DEBUG` used properly, and do `ERROR` logs pass the full exception object (`logger.error("Description", e)`)?
   - [ ] **Clean Logs**: Are sensitive parameters (passwords, JWTs, credit cards, PII/regulated data) scrubbed from logs?

## Distributed Microservices Additional Checklist (When Topology = Microservices)
9. **Inter-Service Boundaries, Messaging & Distributed Tracing**:
   - [ ] **Database-Per-Service & SSOT**: Does the service access ONLY its own database and respect Single Source of Truth (SSOT) master data boundaries via gRPC or Kafka CQRS projections?
   - [ ] **Inter-Service Folder Isolation**: Is internal communication isolated under `modules/<module>/interservice/server/` and `modules/<module>/interservice/client/` rather than mixed with public controllers?
   - [ ] **gRPC, Kafka & Saga**: Are synchronous internal calls using Protobuf over gRPC with Resilience4j circuit breakers? Do Kafka/RabbitMQ messages include `traceparent` and `x-correlation-id` (plus `x-tenant-id` if multi-tenant)? Do multi-service workflows use a Centralized Saga Orchestrator with explicit compensating rollback steps?
   - [ ] **W3C Tracing, MDC Format & Compliance Audit**: Does SLF4J MDC match `[ISO-8601 UTC] [TENANT-ID/APP] [TRACE-ID] [SPAN-ID] [USER-ID] [SERVICE-NAME] [LOG-LEVEL] [LOGGER-NAME] - Message`? Are traces emitted to OpenTelemetry/Jaeger, and in regulated domains, are sensitive data accesses logged to an immutable audit topic?

## Multi-Tenant SaaS Additional Checklist (When Tenancy = Multi-Tenant)
10. **Multi-Tenancy, Schema Isolation & Subscription Entitlements**:
    - [ ] **JWT Tenant Verification & Header Stripping**: Is `tenant_id` extracted strictly from cryptographically verified JWT claims, and are client-submitted `X-Tenant-ID`/`X-User-ID` headers stripped at the API Gateway?
    - [ ] **Schema-Per-Tenant Isolation (if schema-per-tenant is used)**: Is the domain database's `public` schema 100% free of tenant business data, with all tenant tables confined inside `tenant_<identifier>`? Are SQL migrations in `db/migration/tenants/` with `spring.flyway.enabled: false`, `hibernate.ddl-auto: none`, and programmatic `TenantFlywayMigrationRunner` per `tenant_%` schema?
    - [ ] **Shared-Schema Isolation (if discriminator column is used)**: Does every tenant-scoped table have a non-null `tenant_id` column, composite indexes prefixed by `tenant_id`, and strict tenant filtering on every query?
    - [ ] **Entitlement Gating & Graceful Degradation (if module subscriptions apply)**: Is route access gated at the Gateway against the JWT `entitlements` array, and do upstream services degrade gracefully (e.g., export/PDF fallback or null-sink) when optional modules are unsubscribed?

## Finding format
For each finding include:
- Severity: Critical / High / Medium / Low
- Confidence: Confirmed / Likely / Needs verification
- Location: file and line range when available
- Problem and concrete scenario
- Impact
- Recommended fix
- Test that would prevent regression

## Severity guidance
- Critical: likely severe compromise, data loss, or broad outage.
- High: serious security flaw, major incorrect behavior, or substantial outage risk.
- Medium: meaningful bug or reliability/performance issue with bounded impact.
- Low: minor defect or maintainability concern.

Finish with a concise summary, positive observations where relevant, and validation not performed. Do not claim tests ran unless verified.
