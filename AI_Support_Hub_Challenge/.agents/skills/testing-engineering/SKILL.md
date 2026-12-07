---
name: testing-engineering
description: Plans and implements layered tests for React, Flutter, Spring Boot, distributed messaging, and databases, emphasizing behavior, edge cases, reliable fixtures, and regression prevention.
---

# Testing Engineering

## Strategy
Choose test layers based on risk and architecture:
- Unit tests for deterministic domain/business behavior.
- Component/widget tests for user-visible states and interactions.
- Integration tests for persistence, framework wiring, serialization, and messaging boundaries.
- Contract tests for service/API/event compatibility.
- End-to-end tests for a small set of critical user journeys.
- Load/resilience tests for explicit performance and failure requirements.

## Procedure
1. Identify behavior and acceptance criteria.
2. List happy paths, validation errors, boundary cases, authorization failures, concurrency and retry cases.
3. Inspect existing test conventions and fixtures; reuse them where appropriate.
4. Prefer behavior-focused assertions and meaningful test names.
5. Mock external systems at true boundaries; do not mock so much that the test no longer exercises meaningful behavior.
6. Keep tests isolated, deterministic, and independent of execution order.
7. Run focused tests first, then relevant suite/build when practical.
8. Report failures honestly and distinguish pre-existing failures from failures introduced by the change only when evidence supports it.

## Java / Spring Boot
- Use JUnit 5 and Mockito where established.
- Test service business rules, validation, exception mapping (`APIResponse<T>` / `ApiError`), `@PreAuthorize` role authorization, BOLA/IDOR ownership scoping (`user_id`, plus `tenant_id` if multi-tenant, extracted from session context), transaction behavior (`@Transactional(readOnly = true)`), and repository queries.
- Test Two-Tier DTO compliance (`*SummaryResponseDto` vs `*DetailResponseDto` field masking), pagination bounds (`size <= 100`), UTC ISO-8601 (`'Z'`) timestamp serialization, and `X-Idempotency-Key` deduplication.
- Use Spring integration tests for framework wiring; use Testcontainers when appropriate and available.
- When microservices or messaging are used, test gRPC services/clients (`GrpcClientTraceInterceptor`/`GrpcServerTraceInterceptor`), Resilience4j circuit breaker fallbacks, Saga compensating rollback steps, and message consumers for header propagation (`traceparent`, `x-correlation-id`, and `x-tenant-id` if multi-tenant), unsubscribed module entitlement dropping (if applicable), duplicate events, retry/DLQ behavior, and idempotency.

## React
- Test visible behavior, accessible queries, form validation, loading/error/empty states, keyboard interaction, and async requests.
- Verify route-scoped JIT data fetching (no layout storming), on-demand modal/drawer hydration by ID (`GET /{id}`), input debouncing, and `.toUtc()` / `.toLocal()` date handling.
- Avoid assertions tied to implementation details when user-visible behavior is the requirement.

## Flutter
- Test widget states, interactions, navigation, form validation, accessibility semantics where applicable, and async/error behavior.
- Verify controller/subscription disposal (`dispose()`), null-safe JSON deserialization (`??`), input debouncing, and `.toUtc()` / `.toLocal()` timestamp conversion.
- Use integration tests for critical platform/device journeys.

## Database
- Verify migrations against representative schema/data and check rollback/compatibility strategy; for schema-per-tenant services, verify programmatic `db/migration/tenants/` execution across `tenant_%` schemas while keeping `public` 100% free of tenant tables.
- Test query semantics, mandatory pagination (`Pageable`), N+1 prevention (`@EntityGraph` / `JOIN FETCH`), optimistic/pessimistic locking (`@Version` / `@Lock`), and cross-tenant isolation (when multi-tenant).

## Quality bar
A passing test suite does not prove correctness. Identify meaningful gaps, avoid brittle snapshots as the only coverage, and never weaken tests simply to obtain a green result.
