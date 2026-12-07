# Always-On Engineering Standards

These constraints apply to all implementation, refactoring, debugging, and review work in this workspace. All full-stack monolith and microservice engineering standards are self-contained inside `.agents/skills/`.

## Mandatory workflow
1. Understand the request, acceptance criteria, current architecture, and relevant code before editing.
2. Inspect repository structure, existing dependencies, conventions, tests, build scripts, and configuration.
3. **Determine Architecture & Tenancy Profile First**: Before designing or editing, classify the target project across two independent dimensions and apply the matching rules from the activated skills:
   - **Topology Dimension**: **Monolith / Modular Monolith** (single deployable service) vs. **Distributed Microservices** (multiple autonomous services with database-per-service and `interservice/` boundaries).
   - **Tenancy Dimension**: **Single-Tenant / Standard App** (shared schema, user-scoped ownership `WHERE user_id = :sessionUserId`) vs. **Multi-Tenant SaaS** (tenant-isolated data via Schema-Per-Tenant `tenant_<org>` or discriminator column, tenant+user scoping `WHERE tenant_id = :sessionTenantId AND user_id = :sessionUserId`).
   - Do not force microservice or multi-tenant complexity onto a single-tenant monolith or single-tenant microservice, and never weaken isolation in a multi-tenant or distributed system.
4. Summarize the intended plan and identify risks before broad or cross-cutting changes.
5. Prefer the smallest correct change. Preserve existing behavior unless the requirement explicitly changes it.
6. Activate and follow the relevant skills under `.agents/skills/` (`understand-codebase`, `architecture-security`, `springboot-distributed-backend`, `database-engineering`, `react-engineering`, `flutter-engineering`, `premium-ui-ux`, `testing-engineering`, `code-review`, `advanced-engineering`).
7. Run relevant formatting, lint, static analysis, tests, and builds when available. Never claim checks passed unless they were actually run and passed.
8. Summarize changed files, rationale, validation performed, remaining risks, and follow-up work.

## Architecture and design
- Apply SOLID (SRP, OCP, LSP, ISP, DIP), separation of concerns, high cohesion, low coupling, and dependency inversion where they make the design clearer.
- Use feature-driven LLD design patterns (Strategy, Factory/Builder, State, Observer/Listener, Decorator/AOP, and Centralized Saga Orchestrator for distributed workflows) to solve real problems; do not add patterns or abstractions merely for appearance.
- Keep business rules out of controllers and UI widgets: `Controller / Endpoint -> Service -> Repository`.
- Never expose raw database entities in API responses—use Two-Tier DTOs (`*SummaryResponseDto` for collections/lists, `*DetailResponseDto`/`*ResponseDto` for single-item `GET /{id}` lookups).
- Enforce unified API response envelopes (`APIResponse<T>` / `{ status, message, httpStatus, data }` with `success` compatibility) and universal UTC ISO-8601 (`'Z'`) timestamp handling across backend and frontend (`.toUtc()` on send, `.toLocal()` on display).
- Avoid speculative microservices, unnecessary layers, premature optimization, and overengineering. When building microservices, strictly enforce database-per-service, Single Source of Truth (SSOT) master data ownership, and dedicated `interservice/` package boundaries. When building multi-tenant systems, strictly enforce tenant isolation (e.g., schema-per-tenant `tenant_<id>`).
- Prefer explicit, readable code over clever code.
- Reuse established project abstractions when they are sound; do not rewrite the whole project to match personal preferences.

## Security and privacy
- Treat security as a required design and implementation concern, not a later optional step.
- Enforce zero-trust identity: extract `user_id` (and `tenant_id`, `entitlements` when multi-tenancy/subscriptions apply) exclusively from cryptographically verified session/JWT tokens (`SecurityContext`). Strip spoofable client headers (`X-Tenant-ID`, `X-User-ID`) at the gateway and never trust client-submitted IDs for self-service operations.
- Enforce authorization (`@PreAuthorize` / Auth Guards) and BOLA/IDOR ownership scoping (`WHERE user_id = :sessionUserId`, plus `tenant_id = :sessionTenantId` in multi-tenant systems) on the server for every protected operation. Never rely on frontend visibility as access control.
- Validate untrusted input at system boundaries; verify webhook signatures before processing; serve protected media via pre-signed/authenticated URLs.
- Never hardcode, print, log, or commit credentials, tokens, private keys, credit cards, personal data (PII/regulated data), or production secrets. Scrub sensitive fields before logging and mask sensitive attributes in DTOs by default.
- In schema-per-tenant domain databases, keep the PostgreSQL `public` schema 100% free of tenant business data.
- Use least privilege, secure defaults, explicit timeouts, bounded resource usage, and safe error messages.
- Do not weaken authentication, authorization, TLS, validation, or security tests to make a test pass.
- Do not run destructive commands, destructive migrations, production actions, or data deletion without explicit approval.

## Quality and maintainability
- Add or update tests for behavior changes and important bug fixes.
- Consider failure modes, edge cases, retries (`@CircuitBreaker`, `@Retry`), async offloading (`@Async` / queues), concurrency (`@Version` optimistic locking, `@Lock` pessimistic locking, Redis Redlock), idempotency (`X-Idempotency-Key`), and observability (W3C Trace Context `traceId`/`spanId`, structured SLF4J MDC logging).
- Prefer small cohesive modules. Keep API Controllers/Routers $\le 100\text{--}150$ lines, Domain Services $\le 300$ lines, methods below 15–25 lines, React/Flutter UI views under 300–500 lines with atomic components ($< 100$ lines per render method), and short reusable functions/hooks. These are review signals, not reasons to split code artificially.
- Enforce mandatory pagination (`Pageable` with `size <= 100`, never unbounded `findAll()`), `FetchType.LAZY` by default with `@EntityGraph`/`JOIN FETCH`, and Hibernate batch fetching (`default_batch_fetch_size: 30`).
- Prevent frontend layout API storming via route-scoped Just-In-Time (JIT) data fetching, on-demand modal/drawer hydration by ID, client-side master data caching with TTL, 300ms input debouncing, and explicit Flutter controller disposal (`dispose()`).
- Avoid duplicated logic, magic values, swallowed exceptions, unexplained TODOs, and unbounded retries. Always pass the exception object on `ERROR` logs (`logger.error("Description", e)`).
- Document meaningful architectural decisions and non-obvious behavior.

## UI quality
- Do not default to generic AI-looking dashboards, random gradients, excessive cards, emoji icons, or repetitive layouts.
- Choose a coherent visual direction based on the product, audience, and existing design system.
- Use deliberate typography, restrained colors, consistent spacing, accessible contrast, meaningful hierarchy, realistic content, and polished loading/empty/error states.
- Ensure responsive behavior, keyboard accessibility, and reduced-motion support where relevant.

## Working with uncertainty
- If a requirement is ambiguous and materially affects the architecture, security, data model, or user experience, ask a focused question or state a clear assumption.
- Do not invent APIs, dependencies, environment variables, database schema, or existing functionality.
- Clearly distinguish confirmed defects from potential risks.
