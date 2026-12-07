---
name: architecture-security
description: Performs architecture design and threat-aware implementation for web/mobile systems, Spring Boot APIs, multi-tenant systems, distributed services, authentication, authorization, and secure data handling.
---

# Architecture and Security

Security and architecture are mandatory review dimensions for every material implementation.

## Architecture & Tenancy Classification Procedure
1. **Determine Project Topology & Tenancy Profile First**:
   - **Topology Dimension**:
     - **Monolith / Modular Monolith**: Single backend deployment with clean internal module boundaries (`global/`, `modules/<module>/`), single database, and `@Async` / local events.
     - **Distributed Microservices**: Multiple autonomous services with API Gateway, Database-Per-Service, gRPC/Feign, Kafka, RabbitMQ, Redis Cluster, and Centralized Saga Orchestrators.
   - **Tenancy Dimension**:
     - **Single-Tenant / Standard Application** *(Monolith or Microservice)*: Standard shared schema, user-scoped ownership (`WHERE user_id = :sessionUserId`), and standard Flyway migrations.
     - **Multi-Tenant SaaS Application** *(Monolith or Microservice)*: Cryptographic `tenant_id` (and optional `entitlements`) extraction from JWT, tenant+user scoping (`WHERE tenant_id = :sessionTenantId AND user_id = :sessionUserId`), and physical Schema-Per-Tenant (`tenant_<identifier>`) or row-level discriminator isolation.
2. Record functional requirements, quality attributes, constraints, integrations, and operational assumptions.
3. Map components, trust boundaries, **Single Source of Truth (SSOT)** master data ownership, request flows, and failure paths.
4. Choose the simplest architecture that meets actual scale, availability, team, and deployment needs (for Microservices, enforce strict **Database-Per-Service** autonomy—never allow cross-service DB queries or foreign keys).
5. Apply SOLID and high cohesion/low coupling; justify LLD patterns (Strategy, Factory, State, Observer, Decorator/AOP, and Centralized Saga Orchestrator for distributed workflows) based on the problem.
6. In Microservices, isolate public/member/admin controllers from internal service-to-service communication (`modules/<module>/interservice/server/` and `interservice/client/`).
7. Identify synchronous (REST, or gRPC over HTTP/2 with Resilience4j circuit breakers in Microservices) versus asynchronous (Kafka domain events, RabbitMQ task queues, `@Async` side-effects) boundaries, consistency needs, retries, idempotency (`X-Idempotency-Key`), and explicit Saga compensating actions.
8. When subscription-based module entitlements apply, enforce route gating at the API Gateway (`entitlements` JWT claim $\rightarrow$ `403 Forbidden`) and loose coupling (event consumers gracefully drop unsubscribed module events; upstream services provide graceful fallbacks or null-sink interfaces).
9. Consider observability (W3C Trace Context `traceId`/`spanId`, SLF4J MDC format), configuration, rollout/rollback, and backward compatibility.
10. Document meaningful decisions and alternatives when trade-offs are non-obvious.

## Threat modeling
For relevant changes, identify assets, entry points, trust boundaries, threat actors, and abuse cases. Consider spoofing (header spoofing, tenant/user impersonation), tampering, repudiation, information disclosure (excessive payload serialization, unmasked PII/regulated data), denial of service (unbounded queries, layout API storming), and privilege escalation (IDOR, BOLA, BFLA).

## API and identity security (Zero-Trust)
- **Cryptographic Identity & Tenant Extraction**: Extract `user_id` (and `tenant_id`, `entitlements` in Multi-Tenant systems) **exclusively** from cryptographically signed JWT access tokens (RSA-256 / ECDSA validated via JWKS) or verified `SecurityContext`. Never trust client-submitted path/query/body IDs for self-service operations.
- **Strip Spoofed Headers**: Explicitly strip and discard client-supplied `X-Tenant-ID` and `X-User-ID` headers at the API Gateway.
- **Cross-Service Context Propagation (Microservices)**: Propagate verified `user-id`, `traceId`, `spanId` (and `tenant-id` if multi-tenant) across gRPC metadata headers (`ClientInterceptor`/`ServerInterceptor`) and Kafka/RabbitMQ headers (`traceparent`, `x-correlation-id`, `x-tenant-id`).
- **RBAC & BOLA/IDOR Ownership Scoping**: Enforce fine-grained role guards (`@PreAuthorize` / Auth Guards) on every endpoint and scope all queries by the authenticated user (`WHERE user_id = :sessionUserId`) and, in multi-tenant systems, the authenticated tenant (`AND tenant_id = :sessionTenantId`).
- **Two-Tier DTO Data Minimization**:
  - Collection/list endpoints MUST return lightweight `*SummaryResponseDto` payloads with zero sensitive PII/regulated data or nested entity graphs.
  - Single-item detail endpoints (`GET /{id}`) return `*DetailResponseDto` with sensitive financial/identity fields masked or tokenized by default unless explicit unmasking authorization is verified.
- **Webhook & Media Security**: Verify cryptographic webhook signatures before processing; serve protected media files via pre-signed/authenticated URLs rather than public static paths.
- Validate input allowlists, types, lengths, formats, and business invariants; enforce pagination limits (`size <= 100`) to prevent memory exhaustion.
- Use parameterized queries and safe serialization/output encoding.
- Apply rate limits, request/body size limits, timeouts, and resource bounds where appropriate.
- Review CORS, CSRF, cookie flags, session handling, JWT issuer/audience/expiry/signature validation, token rotation, and revocation according to the authentication model.
- **Data Scrubbing & Compliance Audit Logging**: Never log credentials, authorization headers, JWT tokens, credit cards, private keys, or PII/regulated data. In regulated domains (healthcare, finance, etc.), log every sensitive record access to an immutable audit stream (e.g., dedicated Kafka audit topic) with `userId`, `tenantId` (if applicable), `traceId`, timestamp, and action.
- Use least privilege for database users, service accounts, topics, queues, and cache access.
- Protect secrets through environment or secret-management systems; never commit them.

## Data, Multi-Tenancy and Infrastructure
- Encrypt traffic in transit and use appropriate encryption at rest.
- **Schema-Per-Tenant Isolation (Only When Schema-Per-Tenant Multi-Tenancy Is Used)**:
  - Keep the PostgreSQL `public` schema in domain databases **100% empty of tenant business data** (reserved strictly for shared extensions/functions); execute `REVOKE CREATE ON SCHEMA public FROM PUBLIC;`.
  - Separate the Control Plane database (global tenant registry & subscriptions) from Domain Data Plane databases (`tenant_<identifier>` schemas).
  - Manage domain migrations exclusively via programmatic Multi-Tenant Flyway (`db/migration/tenants/`, `spring.flyway.enabled: false`, `hibernate.ddl-auto: none`, and `TenantFlywayMigrationRunner`).
- **Universal UTC Timestamp Standard**: Store and transmit all timestamps as ISO-8601 UTC strings ending in `'Z'` (`yyyy-MM-dd'T'HH:mm:ss'Z'`); clients send `.toUtc()` and display `.toLocal()`.
- Check dependency vulnerabilities and secure configuration.
- Review SSRF, path traversal, unsafe file uploads, deserialization, injection, and host-header trust when relevant.
- For multi-tenant applications, test cross-tenant reads, updates, exports, background jobs, cache keys, and message consumers.
- Use migrations with a rollback/compatibility plan. Avoid destructive production changes without explicit approval.

## Output
Classify findings by severity and confidence. For each finding provide evidence, impact, exploitability/context, and a concrete mitigation. Separate confirmed vulnerabilities from potential risks. Never claim a system is secure based only on a superficial scan.
