---
name: advanced-engineering
description: Handles advanced engineering work including CI/CD, observability, performance profiling, resilience, distributed systems, feature flags, safe migrations, deployment strategies, and automation.
---

# Advanced Engineering

## Start with a measurable goal
Identify the reliability, latency, throughput, cost, developer productivity, or deployment risk to improve. Establish a baseline when possible.

## Observability, Distributed Tracing & Structured Logging
- Use structured logs, metrics, and distributed traces for complementary signals.
- **W3C Trace Context Standard (OpenTelemetry / Micrometer Tracing)**:
  - Generate an immutable global `traceId` at the API Gateway/entry point and a localized `spanId` per service hop.
  - Propagate context across HTTP (`traceparent`, `X-Correlation-ID`), gRPC (`GrpcClientTraceInterceptor` / `GrpcServerTraceInterceptor` with `traceId`, `spanId`, `user-id`, and `tenant-id` if multi-tenant), and Kafka/RabbitMQ (`traceparent`, `x-correlation-id`, and `x-tenant-id` if multi-tenant in record/AMQP headers), binding values to SLF4J MDC before executing business logic.
- **Unified SLF4J MDC Log Pattern & Severity Discipline**:
  - Format: `[ISO-8601 UTC] [TENANT-ID/APP] [TRACE-ID] [SPAN-ID] [USER-ID] [SERVICE-NAME] [LOG-LEVEL] [LOGGER-NAME] - Message`.
  - Enforce severity discipline: `DEBUG/TRACE` (internal state, disabled in prod), `INFO` (business milestones), `WARN` (recoverable issues, fallbacks, retries), `ERROR` (unhandled exceptions/integration failures — always pass the exception object: `logger.error("Description", e)`).
- **Data Scrubbing & Compliance Audit**: Strictly scrub passwords, JWTs, credit cards, national IDs, and PII/regulated data from application logs. In regulated domains (healthcare, finance, etc.), log every sensitive record access to an immutable audit stream (e.g., dedicated Kafka audit topic).
- Push traces via OpenTelemetry Collector to Grafana Tempo / Jaeger and logs to Elasticsearch / Grafana Loki.
- Define actionable alerts and service-level indicators; avoid noisy high-cardinality labels.
- Include health/readiness checks that reflect actual dependency requirements without exposing sensitive details.

## Resilience, Concurrency & Distributed Workflows
- Set explicit timeouts on all network calls (HTTP, gRPC, database, Redis, message brokers).
- Wrap synchronous gRPC and third-party external calls (push notifications, payment gateways, cloud storage, virus scanners) in Resilience4j `@CircuitBreaker` and `@Retry` with exponential backoff and jitter; retry only when the operation is safe or idempotent.
- Offload non-critical side-effects (push notifications, emails/SMS, background audit logging) via `@Async` or RabbitMQ/Kafka queues.
- **Concurrency & Idempotency**:
  - Use Redis Redlock for cross-service resource locking and `@Version` (optimistic) or `@Lock(LockModeType.PESSIMISTIC_WRITE)` (pessimistic) for single-service contention.
  - Require `X-Idempotency-Key` headers on financial and critical state-changing APIs.
- **Centralized Saga Orchestrator (Microservices)**: Manage multi-service distributed transactions via a state-machine Saga Orchestrator with explicit compensating rollback actions for every step—avoid chaotic event choreography.
- **Subscription Entitlements (Multi-Tenant SaaS)**: When modular subscriptions apply, support feature entitlement gating (`entitlements` JWT claim) and graceful degradation/fallbacks when optional modules are unsubscribed.
- Test dependency outages, slow responses, duplicate messages, partial failures, and recovery behavior.

## Performance
- Measure before optimizing.
- Profile CPU, memory, allocation, database time, network calls, frontend rendering, and bundle size as relevant.
- Use representative workloads and document the environment and limits.
- Avoid claiming performance improvements without measurements.

## Delivery and operations
- Prefer repeatable builds, automated tests, dependency/security checks, and explicit deployment gates.
- Use feature flags and staged rollouts for risky changes where appropriate.
- Design migrations and API/event changes for compatibility across mixed application versions.
- Define rollback or forward-fix strategies.
- Treat production access and destructive actions as approval-gated.

## Automation and MCP
- Use tools only when needed and only with authorized access.
- Inspect scripts before running unfamiliar or destructive commands; run help/dry-run modes first when available.
- Do not expose credentials in command arguments, logs, generated artifacts, or commits.
- Ask for approval before deployments, irreversible data changes, or changes to access/security policies.

## Advanced deliverable
Include the goal, assumptions, design choices, failure modes, operational signals, rollout plan, rollback plan, and evidence from tests or measurements.
