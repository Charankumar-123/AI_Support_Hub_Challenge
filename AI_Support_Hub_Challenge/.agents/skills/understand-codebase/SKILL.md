---
name: understand-codebase
description: Builds an accurate understanding of an unfamiliar repository, requirements, architecture, dependencies, data flow, and conventions before implementation or debugging.
---

# Understand the Codebase

## Goal
Build a grounded mental model before proposing or changing code.

## Procedure
1. Clarify the user goal, expected behavior, constraints, and acceptance criteria.
2. Inspect top-level directories, README, build manifests, configuration examples, CI files, and test layout.
3. Identify the runtime, framework versions, application entry points, modules, external integrations, and deployment assumptions.
4. Classify the project's **Topology** (*Monolith / Modular Monolith* vs. *Distributed Microservices*) and **Tenancy** (*Single-Tenant* vs. *Multi-Tenant SaaS — Schema-Per-Tenant or Shared-Schema*).
5. Trace the relevant user or API flow end to end: entry point, validation, business logic, persistence, events, external/inter-service calls (`modules/<module>/interservice/` when microservices are used), and response envelope (`APIResponse<T>` / `PagedResponse<T>`).
6. Identify Single Source of Truth (SSOT) master data ownership, database/tenant isolation model, authorization boundaries (`SecurityContext` / JWT `user_id`, plus `tenant_id` and `entitlements` if multi-tenant), transaction boundaries, error handling, and observability (W3C `traceId`/`spanId` and SLF4J MDC).
7. Search for existing implementations and tests before creating new abstractions.
8. Separate facts discovered in the repository from assumptions that still need confirmation.

## Deliverable
Provide:
- concise system summary
- relevant files and responsibilities
- request/data flow
- existing patterns and conventions
- likely risks and missing information
- a minimal implementation plan

Do not edit files during a discovery-only task. Do not infer that a dependency or service exists unless the repository confirms it.
