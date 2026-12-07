---
name: springboot-distributed-backend
description: Designs, implements, reviews, and troubleshoots Java Spring Boot backends using SOLID, clean boundaries, REST APIs, Kafka, Redis, RabbitMQ, and microservices reliability patterns.
---

# Spring Boot and Distributed Backend Engineering

## Discovery & Architecture Classification
Inspect Java and Spring Boot versions, Maven/Gradle build, module layout, configuration profiles, security setup, persistence layer, messaging integrations, observability, and tests.
**Before writing code, classify the project across two orthogonal dimensions and apply only the matching rules:**
1. **Topology Dimension**:
   - **Monolith / Modular Monolith**: Single deployable Spring Boot application with a single primary database. Use in-process module boundaries and `@Async` or local events. Do NOT introduce gRPC, Feign, or Saga orchestrators unless requested.
   - **Distributed Microservices**: Multiple independent services with API Gateway, gRPC/Feign, Kafka, RabbitMQ, and Redis. Strictly enforce Database-Per-Service, Single Source of Truth (SSOT) master data ownership, `interservice/` package isolation, Centralized Saga Orchestrators, and W3C Trace Context propagation.
2. **Tenancy Dimension**:
   - **Single-Tenant / Standard Application** *(applies to either a Monolith or a Single-Tenant Microservice)*: Standard database schema (`public` or dedicated app schema) with standard Flyway (`spring.flyway.enabled: true`, `classpath:db/migration`) and user-level BOLA/IDOR scoping (`WHERE user_id = :sessionUserId`).
   - **Multi-Tenant SaaS Application** *(applies to Multi-Tenant Microservices or Multi-Tenant Monoliths)*: Enforce cryptographic `tenant_id` (and optional `entitlements`) extraction from JWT, tenant+user scoping (`WHERE tenant_id = :sessionTenantId AND user_id = :sessionUserId`), and the project's tenant isolation strategy (e.g., **Schema-Per-Tenant Flyway** `db/migration/tenants/` with `tenant_<id>` schemas, or discriminator column `tenant_id`).

## Universal Spring Boot Standards (All Projects)
- **Strict Layer Isolation & Line Limits**:
  - `Controller / Endpoint` (Input validation & Routing, $\le 100\text{--}150$ lines) $\rightarrow$ `Domain Service` (Business logic, $\le 300$ lines) $\rightarrow$ `Repository / External Client Interface` (Persistence / Integration).
  - Keep public, member/user, and admin endpoints in isolated controller namespaces.
- **Standard Package & Directory Layout**:
  - `global/` (or `common/`): Cross-cutting concerns shared across the application:
    - `config/`: Security, JWT filters, WebMvc, Auditing, Resilience4j, Cache configs
    - `dto/request/`, `dto/response/`: Shared response envelope models (`APIResponse<T>`, `Response<T>`, `ApiSuccess<T>`, `ApiError`, `PagedResponse<T>`)
    - `controller/`: System-level controllers (JWKS, Health)
    - `service/`: Cross-cutting foundational services
    - `entity/`: Shared mapped superclasses (`CommonAuditEntity`, `AuditableEntityListener`)
    - `exception/`: `ApiException`, `@RestControllerAdvice` global exception handler
    - `grpc/`: *(Microservices only)* Global gRPC interceptors (`GrpcServerTraceInterceptor`, `GrpcClientTraceInterceptor`), channel factories, metadata utilities
    - `util/`: Shared helpers and converters
  - `modules/<module_name>/`: Domain modules (e.g., `auth`, `user`, `session`, `order`, `billing`):
    - `dto/request/`: Module-specific input request DTOs
    - `dto/response/`: Module-specific output response DTOs (`*SummaryResponseDto`, `*DetailResponseDto`)
    - `controller/`: External REST endpoints returning `ResponseEntity<APIResponse<T>>`
    - `service/` & `service/impl/`: Business logic interfaces & implementations returning `APIResponse<T>` via `Response.ok(new ApiSuccess<>(...))`
    - `entity/`: JPA entities extending `CommonAuditEntity` with `@EntityListeners(AuditableEntityListener.class)`
    - `repository/`: Spring Data JPA repositories
    - `util/`: Module-specific helpers
    - `interservice/`: *(Microservices only — Dedicated Inter-Service Communication Layer, strictly isolated from public controllers)*:
      - `server/`: Incoming RPC & internal endpoints (`grpc/*GrpcServiceImpl`, `controller/*InternalController`, `dto/`)
      - `client/`: Outgoing RPC & external calls (`grpc/*GrpcClient`, `feign/*FeignClient`, `resilience/*ResilientClient`, `dto/`)
- **Standard Controller & Service Coding Pattern**:
  - *Controller*:
    ```java
    @GetMapping
    public ResponseEntity<APIResponse<PagedResponse<ResourceSummaryResponseDto>>> getResources(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        APIResponse<PagedResponse<ResourceSummaryResponseDto>> response = resourceService.getResources(pageable);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }
    ```
  - *Service*:
    ```java
    @Override
    @Transactional(readOnly = true)
    public APIResponse<PagedResponse<ResourceSummaryResponseDto>> getResources(Pageable pageable) {
        log.info("Fetching paged resource summaries: page={}, size={}", pageable.getPageNumber(), pageable.getPageSize());
        Page<ResourceEntity> entities = resourceRepository.findAll(pageable);
        List<ResourceSummaryResponseDto> summaryList = entities.getContent().stream()
            .map(this::toSummaryDto)
            .toList();
        PagedResponse<ResourceSummaryResponseDto> pagedData = PagedResponse.of(entities, summaryList);
        return Response.ok(new ApiSuccess<>("Resource summaries fetched successfully.", HttpStatus.OK, pagedData));
    }
    ```
- **Unified API Response Envelope**: Wrap all REST HTTP responses in `{ status, message, httpStatus, data }` with backwards-compatible `success` alias (`{ success, message, status, data }`).
- **Two-Tier DTO Pattern (No Entity Exposure)**:
  - Never expose JPA entities directly to REST or gRPC clients.
  - **Tier 1 (`*SummaryResponseDto`)**: Returned by all collection, table, search, and dropdown endpoints (`GET /api/v1/<resources>`). Contains ONLY lightweight presentation fields (IDs, display names/codes, status badges, active flags). Strictly omit child collections, nested trees, audit trails, and sensitive PII or financial credentials.
  - **Tier 2 (`*DetailResponseDto` / `*ResponseDto`)**: Returned EXCLUSIVELY by single-entity lookup (`GET /api/v1/<resources>/{id}`). Mask or tokenize sensitive attributes (bank accounts, tax IDs, protected identifiers) by default unless explicit administrative unmasking authorization is verified.
- **Mandatory Pagination & N+1 Prevention**:
  - Unbounded `findAll()` on business domain entities is strictly prohibited. Always accept `Pageable` and cap `size <= 100`.
  - Never configure `FetchType.EAGER` on entity associations; default all `@ManyToOne` / `@OneToMany` to `FetchType.LAZY` and use `@EntityGraph(attributePaths = {...})` or `JOIN FETCH` when joins are required.
  - Always configure `spring.jpa.properties.hibernate.default_batch_fetch_size: 30` in `application.yml`.
- **Zero-Trust Identity & Ownership Scoping (BOLA / IDOR / BFLA)**:
  - Extract `user_id` (and `tenant_id`, `entitlements` in Multi-Tenant systems) exclusively from verified `SecurityContext` / JWT claims. Never trust client-submitted user/tenant IDs in path/query/body parameters for self-service operations.
  - Protect every endpoint with explicit `@PreAuthorize` role guards.
  - Scope queries by `WHERE user_id = :sessionUserId` (Single-Tenant) or `WHERE tenant_id = :sessionTenantId AND user_id = :sessionUserId` (Multi-Tenant).
- **Transactions, Concurrency, Caching & Resilience**:
  - Annotate read-only service methods with `@Transactional(readOnly = true)` and never make remote network calls inside database transactions.
  - Apply Optimistic Locking (`@Version`), Pessimistic Locking (`@Lock(LockModeType.PESSIMISTIC_WRITE)`), or Redis Redlock for limited-resource mutations (slot booking, wallet deduction, inventory).
  - Require an `X-Idempotency-Key` header on critical financial and state-changing endpoints.
  - Cache read-heavy reference data with `@Cacheable` and explicitly annotate create/update/delete methods with `@CacheEvict` or `@CachePut`.
  - Wrap external third-party calls (push notifications, payment gateways, cloud storage, virus scanners) in Resilience4j `@CircuitBreaker` and `@Retry` with exponential backoff.
  - Offload non-critical side-effects (push notifications, email/SMS dispatch, background audit logging) via `@Async` or message queues.
- **Universal Timezone & Structured Logging**:
  - Serialize and store all timestamps as ISO-8601 UTC strings ending in `'Z'` (`yyyy-MM-dd'T'HH:mm:ss'Z'`).
  - Follow severity discipline: `DEBUG/TRACE` (disabled in prod), `INFO` (business milestones), `WARN` (recoverable fallbacks/retries), `ERROR` (always pass exception: `logger.error("Description", e)`). Scrub all passwords, JWTs, credit cards, and PII/regulated data from logs.

## SOLID and Feature-Driven LLD Patterns
- **SOLID Discipline**: Enforce Single Responsibility (SRP), Open/Closed (OCP via Strategy interfaces), Liskov Substitution (LSP), Interface Segregation (ISP), and Dependency Inversion (DIP — inject interfaces via constructor injection).
- **LLD Patterns**:
  - *Strategy Pattern*: Interchangeable algorithms (Payment Gateways, Virus Scanners, Regional Pricing).
  - *Factory / Builder Pattern*: Complex object construction and DTO/Protobuf mappings.
  - *Observer / Listener Pattern*: Decoupled event broadcasting and push notifications.
  - *State Pattern*: Entity lifecycle transitions (Sessions, Subscriptions, Orders).
  - *Decorator / AOP Aspect Pattern*: Cross-cutting concerns (File Security Scanning, Audit Logging, Caching).
  - *Centralized Saga Orchestrator (Distributed Microservices)*: State-machine coordinator for multi-service distributed transactions with explicit compensating rollback steps.

## Distributed Microservices Directives (Apply When Topology = Microservices)
- **Database-Per-Service & Master Data Ownership (SSOT)**:
  - Each microservice owns its database exclusively (no cross-service DB queries or foreign keys).
  - Each service is the Single Source of Truth for its designated Master Data entities. Other services needing Master Data must access it via **gRPC** or maintain local read-only projections fed by Kafka `MasterDataUpdated` event streams (CQRS).
- **W3C Distributed Tracing & Unified MDC Log Format**:
  - Generate global `traceId` at API Gateway and local `spanId` per service hop; propagate `traceparent`, `X-Correlation-ID`, `user-id` (and `tenant-id` if multi-tenant) across HTTP, gRPC (`GrpcClientTraceInterceptor`/`GrpcServerTraceInterceptor`), Kafka, and RabbitMQ headers.
  - Unified MDC log format: `[ISO-8601 UTC] [TENANT-ID/APP] [TRACE-ID] [SPAN-ID] [USER-ID] [SERVICE-NAME] [LOG-LEVEL] [LOGGER-NAME] - Message`.
  - Push traces via OpenTelemetry Collector to Grafana Tempo / Jaeger and logs to Elasticsearch / Grafana Loki. For regulated domains (healthcare, finance), log sensitive data access to an immutable Kafka audit topic.
- **Inter-Service Messaging Partitioning**:
  - **gRPC over HTTP/2**: Synchronous low-latency internal RPC wrapped in Resilience4j Circuit Breakers, Timeouts, and Exponential Backoff Retries.
  - **Apache Kafka**: Immutable domain event sourcing, audit logs, and CQRS projections. Use idempotent consumers, retry/DLQ topics, and Outbox pattern when DB and event state must stay consistent.
  - **RabbitMQ**: Heavy background jobs and transactional AMQP task queues (batch processing, media transcoding, report generation) with durable topology, explicit acks, bounded retries, and DLQ.
  - **Redis Cluster**: Low-latency real-time Pub/Sub triggers, WebSocket state distribution, `@Cacheable` caching, and **Redlock Distributed Locking** for cross-service resource allocation.

## Multi-Tenant SaaS Directives (Apply Only When Tenancy = Multi-Tenant)
- **Database Migration & Tenant Isolation Strategy**:
  - Choose the isolation model matching the system architecture:
    - **Option 1: Schema-Per-Tenant Flyway Architecture** *(for strict physical schema isolation per tenant)*:
      - Separate the **Control Plane database** (global tenant registry, subscription plans, platform admins—no `tenant_%` schemas) from **Domain Data Plane databases** (partitioned strictly by `tenant_<identifier>` schemas).
      - Keep the PostgreSQL `public` schema in domain databases **100% empty of tenant business data** (reserved only for extensions like `uuid-ossp`, `pgcrypto`, `pg_trgm`); run `REVOKE CREATE ON SCHEMA public FROM PUBLIC;`.
      - Set `spring.jpa.hibernate.ddl-auto: none` and `spring.flyway.enabled: false`.
      - Store un-prefixed SQL scripts in `src/main/resources/db/migration/tenants/` and execute Flyway programmatically per `tenant_<identifier>` schema on tenant provisioning and at startup via `TenantFlywayMigrationRunner` (storing `flyway_schema_history` inside each tenant schema).
    - **Option 2: Shared-Schema Discriminator Column** *(when schema-per-tenant is not used)*:
      - Use standard Flyway (`spring.flyway.enabled: true`, `classpath:db/migration`) and enforce non-null `tenant_id` columns, B-Tree composite indexes starting with `tenant_id`, and Hibernate `@TenantId` / mandatory query filters on every table.
- **Subscription Entitlements & Loose Coupling (When Module Subscriptions Apply)**:
  - API Gateway validates route access against the JWT `entitlements` claim array, rejecting unsubscribed routes with `HTTP 403 Forbidden` (`FeatureNotSubscribedException`).
  - Publishers emit domain events without hardcoding optional downstream module dependencies; consumers check tenant subscription and drop unsubscribed events; upstream services use graceful fallbacks (e.g., generating a standard export/PDF or using a null-sink interface) when optional modules are disabled.

## Verification
Add tests for success, validation failures, authorization, transaction rollback, retries, duplicate messages, and external-service failures. Run build, tests, and static checks available in the repository.
